package com.vn.boltx.gateway.tcp;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

public class PacketReader {

    private static final int LENGTH_FIELD_SIZE = 2;

    private final int maxPacketSize;

    public PacketReader(int maxPacketSize) {
        this.maxPacketSize = maxPacketSize;
    }

    /**
     * Protocol:
     *
     * | length(2) | payload(N) |
     */
    public GatewayPacket read(InputStream in) throws IOException {

        byte[] lengthBytes = readFully(in, LENGTH_FIELD_SIZE);
        int length = Short.toUnsignedInt(ByteBuffer.wrap(lengthBytes).getShort());

        if (length > maxPacketSize) {
            throw new IOException("Invalid packet length");
        }

        byte[] payload = readFully(in, length);

        return new GatewayPacket(payload);
    }

    private byte[] readFully(InputStream in, int length) throws IOException {

        byte[] data = new byte[length];

        int offset = 0;

        while (offset < length) {

            int read = in.read(data, offset, length - offset);

            if (read == -1) {
                throw new EOFException("Connection closed");
            }

            offset += read;
        }

        return data;
    }
}
