#include "device/VirtualValidator.hpp"
#include "device/SerialValidator.hpp"
#include "xfs4iot/acceptor.hpp"
#include <stdexcept>
#include <thread>

#define CHECK(condition) do { if (!(condition)) throw std::runtime_error(#condition); } while (false)

int main() {
    using Action = VirtualValidator::Action;
    VirtualValidator device;
    std::vector<Json> replies;
    Acceptor cim(device, [&](auto, const auto& frame) { replies.push_back(frame); });
    auto command = [&](const char* name, int id, int client = 1, int timeout = 0) {
        replies.clear();
        cim.command(client, {{"header", {{"name", name}, {"type","command"}, {"version","2.0"},
                                       {"requestId",id}, {"timeout",timeout}}}});
        CHECK(replies.at(0)["header"]["type"] == "acknowledge");
        return replies.back();
    };
    auto insert = [&](int value) {
        CHECK(device.inject(Action::Insert, value));
        CHECK(!device.inject(Action::Insert, value));
        cim.poll();
        CHECK(replies.back()["header"]["type"] == "completion");
    };

    CHECK(!device.inject(Action::Insert, 5000));
    CHECK(command("CashAcceptor.CashIn", 0)["header"]["status"] == "invalidRequestID");
    CHECK(command("CashAcceptor.CashIn", 1)["payload"]["errorCode"] == "noCashInActive");
    command("CashAcceptor.CashInStart", 2);
    CHECK(command("CashAcceptor.CashInStart", 1, 2)["payload"]["errorCode"] == "cashInActive");
    CHECK(command("CashAcceptor.CashInEnd", 2, 2)["payload"]["errorCode"] == "noCashInActive");
    command("CashAcceptor.CashIn", 3);
    CHECK(command("Common.Status", 3)["header"]["status"] == "invalidRequestID");
    CHECK(command("CashAcceptor.CashIn", 4)["header"]["completionCode"] == "sequenceError");
    command("Common.Cancel", 5);
    CHECK(replies.at(1)["header"]["name"] == "Common.Cancel");
    CHECK(replies.at(2)["header"]["completionCode"] == "canceled");
    CHECK(!device.inject(Action::Jam));
    command("CashAcceptor.CashIn", 6, 1, 1);
    std::this_thread::sleep_for(std::chrono::milliseconds(5));
    cim.expire();
    CHECK(replies.back()["header"]["completionCode"] == "timeOut");
    CHECK(!device.inject(Action::Fake));

    int request = 6;
    for (auto n : device.denominations()) {
        command("CashAcceptor.CashIn", ++request);
        insert(n);
    }
    command("CashAcceptor.CashIn", ++request);
    insert(1000);
    command("CashAcceptor.CashIn", ++request);
    const auto end = command("CashAcceptor.CashInEnd", ++request);
    CHECK(replies.at(1)["header"]["completionCode"] == "canceled");
    CHECK(end.at("payload").at("storage").at("unit1").at("deposited").at("type1000KZT1").at("fit") == 2);
    CHECK(device.state().escrow.empty());
    CHECK(device.state().cassette.at(1000) == 2);

    command("CashAcceptor.CashInStart", ++request);
    for (unsigned i = 0; i < device.capacity(); ++i) {
        command("CashAcceptor.CashIn", ++request);
        insert(1000);
    }
    CHECK(command("CashAcceptor.CashIn", ++request)["payload"]["errorCode"] == "tooManyItems");
    cim.disconnect(2);
    CHECK(device.state().escrow.size() == device.capacity());
    cim.disconnect(1);
    CHECK(device.state().escrow.empty() && device.state().cassette.at(1000) == 2);
    CHECK(!cim.state()["cashInActive"].get<bool>());
    SerialValidator serial("COM1");
    CHECK(!serial.enable(true) && !serial.commit() && !serial.rollback());
}
