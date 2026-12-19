#pragma once
#include "IBillValidator.hpp"

class VirtualValidator final : public IBillValidator {
public:
    const std::vector<int>& denominations() const override;
    unsigned capacity() const override { return 200; }
    const DeviceState& state() const override { return state_; }
    bool enable(bool enabled) override;
    std::optional<Reading> poll() override;
    bool commit() override;
    bool rollback() override;

    enum class Action { Insert, Fake, Jam };
    bool inject(Action action, int denomination = 0);

private:
    DeviceState state_;
    bool enabled_ = false;
    std::optional<Reading> pending_;
};
