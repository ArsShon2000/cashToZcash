#pragma once
#include <cstdint>
#include <map>
#include <optional>
#include <vector>

struct DeviceState {
    std::vector<int> escrow;
    std::map<int, std::uint64_t> cassette;
    bool jammed = false;
};

struct Reading {
    enum Kind { Accepted, Invalid, Counterfeit, Jam } kind;
    int denomination = 0;
};

// All operations run on the service's serialized dispatch path.
// A hardware implementation must buffer serial input outside this path.
class IBillValidator {
public:
    virtual ~IBillValidator() = default;
    virtual const std::vector<int>& denominations() const = 0;
    virtual unsigned capacity() const = 0;
    virtual const DeviceState& state() const = 0;
    virtual bool enable(bool enabled) = 0;
    virtual std::optional<Reading> poll() = 0;
    virtual bool commit() = 0;
    virtual bool rollback() = 0;
};
