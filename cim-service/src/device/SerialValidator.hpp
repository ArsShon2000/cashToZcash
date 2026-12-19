#pragma once
#include "IBillValidator.hpp"
#include <string>
#include <utility>

// Disabled until a validator model, framing protocol and KZT channel map are known.
// Never report receipt or storage of money without a device acknowledgement.
class SerialValidator final : public IBillValidator {
public:
    explicit SerialValidator(std::string port) : port_(std::move(port)) {}
    const std::vector<int>& denominations() const override { return channels_; }
    unsigned capacity() const override { return 0; }
    const DeviceState& state() const override { return state_; }
    bool enable(bool) override { return false; }
    std::optional<Reading> poll() override { return std::nullopt; }
    bool commit() override { return false; }
    bool rollback() override { return false; }
    const std::string& port() const { return port_; }

private:
    std::string port_;
    std::vector<int> channels_;
    DeviceState state_;
};
