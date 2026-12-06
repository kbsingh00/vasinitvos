package com.github.serezhka.jap2server.internal;

import com.github.serezhka.jap2server.internal.handler.mirroring.MirroringHandler;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.ServerSocketChannel;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetSocketAddress;

public class MirroringReceiver implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(MirroringHandler.class);

    private final int port;
    private final MirroringHandler mirroringHandler;
    private static io.netty.channel.Channel current;
    private final java.util.concurrent.CountDownLatch bound = new java.util.concurrent.CountDownLatch(1);

    public void awaitBound() throws InterruptedException {
        bound.await(3, java.util.concurrent.TimeUnit.SECONDS);
    }

    public MirroringReceiver(int port, MirroringHandler mirroringHandler) {
        this.port = port;
        this.mirroringHandler = mirroringHandler;
    }

    @Override
    public void run() {
        var serverBootstrap = new ServerBootstrap();
        var bossGroup = eventLoopGroup();
        var workerGroup = eventLoopGroup();
        try {
            serverBootstrap
                    .group(bossGroup, workerGroup)
                    .channel(serverSocketChannelClass())
                    .localAddress(new InetSocketAddress(port))
                    .childHandler(new ChannelInitializer<SocketChannel>() {
                        @Override
                        public void initChannel(final SocketChannel ch) {
                            ch.pipeline().addLast(mirroringHandler);
                        }
                    })
                    .childOption(ChannelOption.TCP_NODELAY, true)
                    .childOption(ChannelOption.SO_REUSEADDR, true)
                    .childOption(ChannelOption.SO_KEEPALIVE, true);
            io.netty.channel.ChannelFuture channelFuture;
            synchronized (MirroringReceiver.class) {
                // A sender that vanished without TEARDOWN leaves the old listener on the port.
                if (current != null) current.close().syncUninterruptibly();
                channelFuture = serverBootstrap.option(ChannelOption.SO_REUSEADDR, true).bind().sync();
                current = channelFuture.channel();
            }
            bound.countDown();
            log.info("Mirroring receiver listening on port: {}", port);
            channelFuture.channel().closeFuture().sync();
        } catch (InterruptedException e) {
            log.info("Mirroring receiver interrupted");
        } finally {
            log.info("Mirroring receiver stopped");
            bound.countDown();
            bossGroup.shutdownGracefully();
            workerGroup.shutdownGracefully();
        }
    }

    private EventLoopGroup eventLoopGroup() {
        return new NioEventLoopGroup();
    }

    private Class<? extends ServerSocketChannel> serverSocketChannelClass() {
        return NioServerSocketChannel.class;
    }
}
