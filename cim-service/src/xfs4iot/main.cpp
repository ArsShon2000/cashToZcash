// Это тестовый демонстрационный сервер для CIM. Он не предназначен для использования в реальных продуктах и не гарантирует безопасность или надежность.
// но у меня уже есть рабочий прототип, который я могу использовать для тестирования и демонстрации возможностей CIM.
// Проект рабочего драйвера CIM можно найти на GitHub, но он у меня приватный, записал видео и оставил в корне проекта (Рабочий драйвер.mp4) 


#include "acceptor.hpp"
#include "device/VirtualValidator.hpp"
#include "device/SerialValidator.hpp"
#include <ixwebsocket/IXNetSystem.h>
#include <ixwebsocket/IXWebSocketServer.h>
#include <atomic>
#include <iostream>
#include <mutex>
#include <thread>

using Client = Acceptor::Client;
using Socket = std::weak_ptr<ix::WebSocket>;



// Java and CLI clients do not send Origin. Restrict browser clients to
// the local demo or the panel served from the same LAN host as /sim.
bool allowedOrigin(const ix::WebSocketHttpHeaders& headers, bool panel) {
    const auto origin = headers.find("Origin");
    if (origin == headers.end()) return true;
    const auto host = headers.find("Host");
    if (host == headers.end()) return false;
    const auto address = host->second.substr(0, host->second.find(':'));
    for (const std::string port : {":5173", ":4173"}) {
        if (origin->second == "http://127.0.0.1" + port ||
            origin->second == "http://localhost" + port ||
            (panel && origin->second == "http://" + address + port)) return true;
    }
    return false;
}

class Service {
    struct Peer {
        Socket socket;
        bool panel;
    };
    std::atomic<Client> next_{1};
    std::mutex mutex_;
    std::map<Client, Peer> peers_;
    VirtualValidator validator_;
    Acceptor device_{validator_, [this](Client id, const Json& message) {
        if (auto ws = peers_.at(id).socket.lock()) ws->sendText(message.dump());
    }};
    Json previous_;

    void simulate(ix::WebSocket& ws, const Json& input) {
        auto error = [&](const char* reason) {
            ws.sendText(Json{{"event","error"}, {"reason",reason}}.dump());
        };
        using Action = VirtualValidator::Action;
        if (!input.is_object() || !input.contains("action")) return error("invalidAction");
        const auto& kind = input["action"];
        Action action;
        int n = 0;
        if (kind == "insert") {
            auto value = input.value("denomination", Json(nullptr));
            if (!value.is_number_integer() || value <= 0 || value > INT32_MAX)
                return error("invalidDenomination");
            n = value.get<int>();
            action = Action::Insert;
        } else if (kind == "fake") action = Action::Fake;
        else if (kind == "jam") action = Action::Jam;
        else return error("invalidAction");

        if (!validator_.inject(action, n)) return error("notReady");
        device_.poll();
    }

    void broadcast(bool force = false) {
        auto state = device_.state();
        if (!force && previous_ == state) return;
        previous_ = state;
        for (const auto& [id, peer] : peers_) {
            if (peer.panel)
                if (auto ws = peer.socket.lock()) ws->sendText(state.dump());
        }
    }

public:
    void bind(ix::WebSocketServer& server, bool panel) {
        server.disablePerMessageDeflate();
        server.setOnConnectionCallback([this,panel](Socket socket, auto) {
            auto ws = socket.lock();
            if (!ws) return;
            ws->setOnMessageCallback([this,panel,socket,id=next_++](const ix::WebSocketMessagePtr& msg) {
                using Type = ix::WebSocketMessageType;
                auto ws = socket.lock();
                if (!ws) return;
                std::lock_guard lock(mutex_);
                if (msg->type == Type::Open) {
                    if (!allowedOrigin(msg->openInfo.headers, panel)) {
                        ws->close(1008, "Invalid browser origin");
                        return;
                    }
                    const auto& path = msg->openInfo.uri;
                    if (panel ? path != "/sim" :
                        (path != "/xfs4iot/v1.0" && path != "/xfs4iot/v1.0/cashacceptor")) {
                        ws->close(1008, "Unknown endpoint");
                        return;
                    }
                    peers_.emplace(id, Peer{socket,panel});
                    if (panel) broadcast(true);
                } else if (msg->type == Type::Close || msg->type == Type::Error) {
                    peers_.erase(id);
                    device_.disconnect(id);
                    broadcast();
                } else if (msg->type == Type::Message && peers_.count(id)) {
                    if (msg->binary || msg->str.size() > 16384) {
                        ws->close(1008, "Expected JSON text up to 16 KiB");
                        return;
                    }
                    device_.expire();
                    auto data = Json::parse(msg->str, nullptr, false);
                    if (panel) simulate(*ws, data);
                    else device_.command(id, data);
                    broadcast();
                }
            });
        });
    }

    void tick() {
        std::lock_guard lock(mutex_);
        device_.expire();
        device_.poll();
        broadcast();
    }
};

int main(int argc, char** argv) {
    if (argc == 3 && std::string(argv[1]) == "--serial") {
        SerialValidator serial(argv[2]);
        std::cerr << "Serial protocol not configured for " << serial.port() << std::endl;
        return 2;
    }
    if (argc > 2 || (argc == 2 && std::string(argv[1]) != "--lan")) {
        std::cerr << "Usage: cim-service [--lan]\n";
        return 1;
    }
    ix::initNetSystem();
    Service service;
    const char* host = argc == 2 ? "0.0.0.0" : "127.0.0.1";
    ix::WebSocketServer backend(5846, "127.0.0.1"), panel(5847, host);
    service.bind(backend, false);
    service.bind(panel, true);
    for (auto server : {&backend, &panel}) {
        auto [ok, error] = server->listen();
        if (!ok) {
            std::cerr << error << std::endl;
            return 1;
        }
    }
    backend.start();
    panel.start();
    std::cout << "CIM ws://127.0.0.1:5846/xfs4iot/v1.0\nPanel ws://" << host << ":5847/sim" << std::endl;
    for (;;) {
        std::this_thread::sleep_for(std::chrono::milliseconds(25));
        service.tick();
    }
}
