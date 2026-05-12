package com.vn.boltx.gateway.tcp;

import java.math.BigInteger;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

public class IpWhitelist {

    private final boolean allowAll;
    private final List<IpRange> ranges;

    private IpWhitelist(boolean allowAll, List<IpRange> ranges) {
        this.allowAll = allowAll;
        this.ranges = ranges;
    }

    public static IpWhitelist parse(String value) {
        if (value == null || value.isBlank()) {
            return new IpWhitelist(false, List.of());
        }

        String trimmed = value.trim();
        if ("*".equals(trimmed)) {
            return new IpWhitelist(true, List.of());
        }

        List<IpRange> ranges = new ArrayList<>();
        for (String token : trimmed.split(",")) {
            String rule = token.trim();
            if (!rule.isEmpty()) {
                ranges.add(parseRule(rule));
            }
        }

        return new IpWhitelist(false, List.copyOf(ranges));
    }

    public boolean isAllowed(InetAddress address) {
        if (allowAll) {
            return true;
        }

        IpAddress ipAddress = IpAddress.from(address);
        return ranges.stream().anyMatch(range -> range.contains(ipAddress));
    }

    private static IpRange parseRule(String rule) {
        try {
            if (rule.contains("/")) {
                return parseCidr(rule);
            }

            if (rule.contains("-")) {
                String[] parts = rule.split("-", 2);
                return new IpRange(IpAddress.from(parts[0].trim()), IpAddress.from(parts[1].trim()));
            }

            IpAddress address = IpAddress.from(rule);
            return new IpRange(address, address);
        } catch (UnknownHostException | IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid IP whitelist rule: " + rule, e);
        }
    }

    private static IpRange parseCidr(String rule) throws UnknownHostException {
        String[] parts = rule.split("/", 2);
        IpAddress base = IpAddress.from(parts[0].trim());
        int prefixLength = Integer.parseInt(parts[1].trim());
        int bitLength = base.bitLength();

        if (prefixLength < 0 || prefixLength > bitLength) {
            throw new IllegalArgumentException("Invalid CIDR prefix length: " + rule);
        }

        int hostBits = bitLength - prefixLength;
        BigInteger max = BigInteger.ONE.shiftLeft(bitLength).subtract(BigInteger.ONE);
        BigInteger hostMask = BigInteger.ONE.shiftLeft(hostBits).subtract(BigInteger.ONE);
        BigInteger networkMask = max.xor(hostMask);
        BigInteger start = base.value().and(networkMask);
        BigInteger end = start.or(hostMask);

        return new IpRange(new IpAddress(start, bitLength), new IpAddress(end, bitLength));
    }

    private record IpRange(IpAddress start, IpAddress end) {

        private IpRange {
            if (start.bitLength() != end.bitLength()) {
                throw new IllegalArgumentException("IP range version mismatch");
            }

            if (start.value().compareTo(end.value()) > 0) {
                throw new IllegalArgumentException("IP range start must be less than or equal to end");
            }
        }

        private boolean contains(IpAddress address) {
            if (address.bitLength() != start.bitLength()) {
                return false;
            }

            return address.value().compareTo(start.value()) >= 0
                    && address.value().compareTo(end.value()) <= 0;
        }
    }

    private record IpAddress(BigInteger value, int bitLength) {

        private static IpAddress from(String value) throws UnknownHostException {
            return from(InetAddress.getByName(value));
        }

        private static IpAddress from(InetAddress address) {
            byte[] bytes = address.getAddress();
            return new IpAddress(new BigInteger(1, bytes), bytes.length * 8);
        }
    }
}
