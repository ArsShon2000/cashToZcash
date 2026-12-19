#pragma once
#include <chrono>
#include <functional>
#include "device/IBillValidator.hpp"
#include <nlohmann/json.hpp>

using Json = nlohmann::json;

class Acceptor {
public:
    using Clock = std::chrono::steady_clock;
    using Client = uint64_t;
    using Sender = std::function<void(Client, const Json&)>;
    Acceptor(IBillValidator& device, Sender send) : device_(device), send_(std::move(send)) {}

    void command(Client client, const Json& message);
    void poll();
    void disconnect(Client client);
    void expire();
    Json state() const;

private:
    void finishRead(const std::string& code, Json data = Json::object());
    void resetSession();

    IBillValidator& device_;
    Sender send_;
    Client owner_ = 0;
    Json readHeader_;
    Clock::time_point deadline_;

    std::string refusal_;
};
