#include "acceptor.hpp"
#include <algorithm>


namespace {
Json capabilities(unsigned capacity) {
    Json interfaces = Json::array();
    auto add = [&](std::string name, std::vector<std::string> commands, std::vector<std::string> events) {
        Json info = {{"name", name}, {"commands",Json::object()}, {"events",Json::object()}};
        for (const auto& command : commands)
            info["commands"][name + "." + command]["versions"] = {"2.0"};
        for (const auto& event : events)
            info["events"][name + "." + event]["versions"] = {"2.0"};
        interfaces.push_back(info);
    };
    add("Common", {"Capabilities", "Status", "Cancel"}, {});
    add("CashAcceptor", {"CashInStart", "CashIn", "CashInEnd", "CashInRollback"},
        {"InsertItemsEvent", "InputRefuseEvent"});
    add("CashManagement", {"GetBankNoteTypes"}, {"NoteErrorEvent", "ItemsTakenEvent"});
    Json positions = Json::array({
        {{"position","inDefault"}, {"usage",{{"in",true}}}, {"shutterControl",true}},
        {{"position","outDefault"}, {"usage",{{"refuse",true},{"rollback",true}}},
         {"itemsTakenSensor",true}, {"presentControl",true}}
    });
    return {{"interfaces",interfaces}, {"cashAcceptor", {
        {"type","selfServiceBill"}, {"maxCashInItems",1}, {"intermediateStacker",capacity},
        {"shutterControl",true}, {"itemsTakenSensor",true}, {"positions",positions}
    }}};
}

std::string key(int value) {
    return "type" + std::to_string(value) + "KZT1";
}

Json envelope(Json header, const std::string& type, Json data = Json::object()) {
    header["type"] = type;
    return {{"header", header}, {"payload", data}};
}

Json completion(Json header, const std::string& code, Json data = Json::object()) {
    // CWA 17852 uses null for success. The demo client also reads payload.completionCode.
    header["completionCode"] = code == "success" ? Json(nullptr) : Json(code);
    data["completionCode"] = code;
    return envelope(header, "completion", data);
}

Json event(Json header, const std::string& name, Json data = Json::object()) {
    header["name"] = name;
    header["version"] = "2.0";
    return envelope(header, "event", data);
}

bool positive(const Json& id) {
    return id.is_number_integer() && id > 0 && id <= INT32_MAX;
}
}

Json Acceptor::state() const {
    Json cassette = Json::object();
    for (auto [value, count] : device_.state().cassette)
        cassette[std::to_string(value)] = count;
    return {{"cassette",cassette}, {"capacity",device_.capacity()}, {"event","state"}, {"cashInActive",owner_ != 0}, {"ready",!readHeader_.is_null()},
            {"jammed",device_.state().jammed}, {"escrow",device_.state().escrow}, {"refusal",refusal_}};
}

void Acceptor::resetSession() {
    readHeader_ = nullptr;
    owner_ = 0;
    refusal_.clear();
}

void Acceptor::disconnect(Client client) {
    if (owner_ == client && device_.rollback()) resetSession();
}

void Acceptor::finishRead(const std::string& code, Json data) {
    if (readHeader_.is_null()) return;
    device_.enable(false);
    send_(owner_, completion(readHeader_, code, data));
    readHeader_ = nullptr;
}

void Acceptor::expire() {
    if (!readHeader_.is_null() && Clock::now() >= deadline_) finishRead("timeOut");
}

void Acceptor::command(Client client, const Json& message) {
    auto reply = [&](const Json& data) { send_(client, data); };
    Json h = {{"name","Common.Unknown"}, {"version","2.0"}};
    auto reject = [&](const char* status) {
        h["status"] = status;
        reply(envelope(h, "acknowledge"));
    };
    if (!message.is_object() || !message.contains("header") || !message["header"].is_object())
        return reject("invalidMessage");
    auto in = message["header"];
    if (in["type"] != "command" || !in["name"].is_string() || !in["version"].is_string())
        return reject("invalidMessage");
    auto id = in["requestId"];
    h = {{"name",in["name"]}, {"version",in["version"]}, {"requestId",id}};
    if (!positive(id) || (client == owner_ && !readHeader_.is_null() && readHeader_["requestId"] == id))
        return reject("invalidRequestID");
    reply(envelope(h, "acknowledge"));
    auto done = [&](const std::string& code, Json data = Json::object()) {
        reply(completion(h, code, data));
    };
    auto error = [&](const char* code) { done("commandErrorCode", {{"errorCode",code}}); };
    auto data = message.value("payload", Json(nullptr));
    if (data.is_null()) data = Json::object();
    auto timeout = in.value("timeout", Json(0));
    if (!data.is_object() || (!positive(timeout) && !(timeout.is_number_integer() && timeout == 0)))
        return done("invalidData");

    const std::string name = h["name"];
    if (name == "Common.Capabilities") {
        h["version"] = "3.0";
        return done("success", capabilities(device_.capacity()));
    }
    if (name == "Common.Status") {
        h["version"] = "3.0";
        return done("success", {
            {"common", {{"device",device_.state().jammed ? "hardwareError" : "online"}}},
            {"cashAcceptor", {
                {"intermediateStacker",device_.state().escrow.empty() ? "empty" :
                  device_.state().escrow.size() >= device_.capacity() ? "full" : "notEmpty"},
                {"stackerItems",device_.state().escrow.empty() ? "noItems" : "customerAccess"},
                {"banknoteReader",device_.state().jammed ? "inoperable" : "ok"}
            }}
        });
    }
    if (name == "CashManagement.GetBankNoteTypes") {
        Json items;
        int noteId = 0;
        for (int n : device_.denominations())
            items[key(n)] = {{"cashItem", {{"noteID",++noteId}, {"currency","KZT"},
                             {"value",n}, {"release",1}}}, {"enabled",true}};
        return done("success", {{"items",items}});
    }
    if (name == "Common.Cancel") {
        auto ids = data["requestIds"];
        if (!ids.is_null() && (!ids.is_array() || !std::all_of(ids.begin(), ids.end(), positive)))
            return done("invalidData");
        done("success");
        if (owner_ == client && !readHeader_.is_null() &&
            (ids.is_null() || std::find(ids.begin(), ids.end(), readHeader_["requestId"]) != ids.end()))
            finishRead("canceled");
        return;
    }
    if (name == "CashAcceptor.CashInStart") {
        if (owner_) return error("cashInActive");
        if (data.value("inputPosition",Json("inDefault")) != "inDefault" ||
            data.value("outputPosition",Json("outDefault")) != "outDefault")
            return error("unsupportedPosition");
        if (data.value("totalItemsLimit", Json(0)) != 0 || !data["amountLimit"].is_null())
            return done("unsupportedData");
        owner_ = client;
        return done("success");
    }
    bool rollback = name == "CashAcceptor.CashInRollback";
    if (!rollback && name != "CashAcceptor.CashIn" && name != "CashAcceptor.CashInEnd")
        return done("unsupportedCommand");
    if (client != owner_) return error("noCashInActive");
    if (device_.state().jammed && !rollback) return done("hardwareError");
    if (name == "CashAcceptor.CashIn") {
        if (!readHeader_.is_null()) return done("sequenceError");
        if (device_.state().escrow.size() >= device_.capacity()) return error("tooManyItems");
        if (!device_.enable(true)) return done("hardwareError");
        readHeader_ = h;
        deadline_ = timeout == 0 ? Clock::time_point::max()
                                 : Clock::now() + std::chrono::milliseconds(timeout.get<int>());
        return reply(event(h, "CashAcceptor.InsertItemsEvent"));
    }

    // End or rollback can arrive while the client is waiting for the next note.
    finishRead("canceled");
    if (rollback) {
        bool returned = !device_.state().escrow.empty();
        if (!device_.rollback()) return done("hardwareError");
        resetSession();
        done("success");
        if (returned)
            reply(envelope({{"name","CashManagement.ItemsTakenEvent"}, {"version","2.0"}},
                           "unsolicited", {{"position","outDefault"}}));
        return;
    }
    if (device_.state().escrow.empty()) return error("noItems");
    Json deposited;
    std::map<int, int> counts;
    for (int n : device_.state().escrow) {
        deposited[key(n)]["fit"] = ++counts[n];
    }
    if (!device_.commit()) return done("hardwareError");
    resetSession();
    done("success", {{"storage", {{"unit1", {{"deposited",deposited}}}}}});
}

void Acceptor::poll() {
    if (readHeader_.is_null()) return;
    auto reading = device_.poll();
    if (!reading) return;
    refusal_.clear();
    switch (reading->kind) {
    case Reading::Jam:
        send_(owner_, event(readHeader_, "CashManagement.NoteErrorEvent", {{"reason","otherNoteError"}}));
        return finishRead("hardwareError");
    case Reading::Invalid:
    case Reading::Counterfeit:
        refusal_ = reading->kind == Reading::Counterfeit ? "counterfeit" : "invalidBill";
        send_(owner_, event(readHeader_, "CashAcceptor.InputRefuseEvent", {{"reason",refusal_}}));
        return finishRead("success", {{"items",nullptr}});
    case Reading::Accepted:
        return finishRead("success", {{"items", {{key(reading->denomination), {{"fit",1}}}}}});
    }
}
