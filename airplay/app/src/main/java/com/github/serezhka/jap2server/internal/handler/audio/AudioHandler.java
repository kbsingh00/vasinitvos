package com.github.serezhka.jap2server.internal.handler.audio;

import com.github.serezhka.jap2lib.AirPlay;
import com.github.serezhka.jap2server.AirplayDataConsumer;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.socket.DatagramPacket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;

public class AudioHandler extends SimpleChannelInboundHandler<DatagramPacket> {

    private static final Logger log = LoggerFactory.getLogger(AudioHandler.class);

    private final AirPlay airPlay;
    private final AirplayDataConsumer dataConsumer;

    private final AudioPacket[] buffer = new AudioPacket[512];

    private int nextSeqNum = -1;
    private int packetsInBuffer;

    public AudioHandler(AirPlay airPlay, AirplayDataConsumer dataConsumer) {
        this.airPlay = airPlay;
        this.dataConsumer = dataConsumer;
        for (int i = 0; i < buffer.length; i++) {
            buffer[i] = new AudioPacket();
        }
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, DatagramPacket msg) throws Exception {
        ByteBuf content = msg.content();

        byte[] headerBytes = new byte[12];
        content.readBytes(headerBytes);

        int flag = headerBytes[0] & 0xFF;
        int type = headerBytes[1] & 0x7F;

        int curSeqNo = ((headerBytes[2] & 0xFF) << 8) | (headerBytes[3] & 0xFF);

        long timestamp = (headerBytes[7] & 0xFF) | ((headerBytes[6] & 0xFF) << 8) |
                ((headerBytes[5] & 0xFF) << 16) | ((headerBytes[4] & 0xFF) << 24);

        long ssrc = (headerBytes[11] & 0xFF) | ((headerBytes[6] & 0xFF) << 8) |
                ((headerBytes[9] & 0xFF) << 16) | ((headerBytes[8] & 0xFF) << 24);

        // Sequence numbers are 16-bit and wrap. A late or repeated packet is dropped; a jump too large to
        // buffer (a new stream, a long stall) restarts from the packet in hand.
        if (nextSeqNum < 0) nextSeqNum = curSeqNo;
        int ahead = (short) (curSeqNo - nextSeqNum);
        if (ahead < 0 && ahead > -buffer.length) return;
        if (ahead < 0 || ahead >= buffer.length) {
            for (AudioPacket stale : buffer) stale.available(false);
            nextSeqNum = curSeqNo;
        }

        /*log.debug("Got audio packet. flag: {}, type: {}, nextSeqNum: {}, curSecNum: {}, audio packets in buffer: {}",
                flag, type, nextSeqNum, curSeqNo, packetsInBuffer);*/

        AudioPacket audioPacket = buffer[curSeqNo % buffer.length];
        audioPacket
                .flag(flag)
                .type(type)
                .sequenceNumber(curSeqNo)
                .timestamp(timestamp)
                .ssrc(ssrc)
                .available(true)
                .encodedAudioSize(content.readableBytes())
                .encodedAudio(packet -> content.readBytes(packet, 0, content.readableBytes()));
        packetsInBuffer++;

        // Play everything that is in order. A packet lost on the network must not stall the stream: once
        // MAX_WAIT later packets are waiting behind the gap, skip it and carry on with a ~11 ms dropout.
        while (true) {
            AudioPacket head = buffer[nextSeqNum % buffer.length];
            if (head.isAvailable() && head.getSequenceNumber() == nextSeqNum) {
                airPlay.decryptAudio(head.getEncodedAudio(), head.getEncodedAudioSize());
                dataConsumer.onAudio(Arrays.copyOfRange(head.getEncodedAudio(), 0, head.getEncodedAudioSize()));
                head.available(false);
                packetsInBuffer--;
            } else if ((short) (curSeqNo - nextSeqNum) < MAX_WAIT) {
                break;
            }
            nextSeqNum = (nextSeqNum + 1) & 0xFFFF;
            if ((short) (curSeqNo - nextSeqNum) < 0) break; // caught up with the newest packet
        }
    }

    /** Packets that may queue behind a missing one before it is given up on: about 65 ms of audio. */
    private static final int MAX_WAIT = 6;
}
