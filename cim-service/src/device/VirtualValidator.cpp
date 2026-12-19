#include "VirtualValidator.hpp"
#include <algorithm>
#include <utility>

const std::vector<int>& VirtualValidator::denominations() const {
    static const std::vector<int> notes{1000, 2000, 5000, 10000};
    return notes;
}

bool VirtualValidator::enable(bool enabled) {
    if (enabled && (state_.jammed || state_.escrow.size() >= capacity())) return false;
    enabled_ = enabled;
    return true;
}

bool VirtualValidator::inject(Action action, int n) {
    if (!enabled_ || pending_) return false;
    enabled_ = false;
    const auto& notes = denominations();
    if (action == Action::Jam) {
        state_.jammed = true;
        pending_ = Reading{Reading::Jam};
    } else if (action == Action::Fake) {
        pending_ = Reading{Reading::Counterfeit};
    } else if (std::find(notes.begin(), notes.end(), n) == notes.end()) {
        pending_ = Reading{Reading::Invalid};
    } else {
        state_.escrow.push_back(n);
        pending_ = Reading{Reading::Accepted, n};
    }
    return true;
}

std::optional<Reading> VirtualValidator::poll() {
    return std::exchange(pending_, std::nullopt);
}

bool VirtualValidator::commit() {
    if (state_.jammed || enabled_ || pending_ || state_.escrow.empty()) return false;
    for (int note : state_.escrow) ++state_.cassette[note];
    state_.escrow.clear();
    return true;
}

bool VirtualValidator::rollback() {
    enabled_ = false;
    pending_.reset();
    state_.jammed = false;
    state_.escrow.clear();
    return true;
}
