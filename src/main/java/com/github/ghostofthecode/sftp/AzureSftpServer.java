package com.github.ghostofthecode.sftp;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import org.apache.sshd.common.file.root.RootedFileSystem;
import org.apache.sshd.common.file.root.RootedFileSystemProvider;
import org.apache.sshd.common.keyprovider.ClassLoadableResourceKeyPairProvider;
import org.apache.sshd.core.CoreModuleProperties;
import org.apache.sshd.server.ServerBuilder;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.auth.password.StaticPasswordAuthenticator;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;

import com.github.ghostofthecode.sftp.fs.PosixEmulatorWrapperUtil;

import lombok.SneakyThrows;

public class AzureSftpServer {

    final String rootDir;
    final List<String> hostKeyResourcePaths;
    final AtomicReference<AwaitableValue<SshServer>> sshServerRef = new AtomicReference<>();

    int port = 22;
    Function<String, FileSystem> azureBlobFileSystem;

    public AzureSftpServer(String rootDir, List<String> hostKeyResourcePaths) {
        this.rootDir = Objects.requireNonNull(rootDir);
        this.hostKeyResourcePaths = Objects.requireNonNull(hostKeyResourcePaths);
    }

    public Awaitable start() throws IOException {
        var currentServer = sshServerRef.get();
        if (currentServer != null) {
            return currentServer;
        }

        var closeSynchronizer = new CountDownLatch(1);
        var sshServer = createSshServer();
        var awaitableSshServer = new AwaitableValue<SshServer>() {
            @Override
            public void await() throws InterruptedException {
                closeSynchronizer.await();
            }
            @Override
            public SshServer get() {
                return sshServer;
            }
        };

        currentServer = sshServerRef.compareAndExchange(null, awaitableSshServer);
        if (currentServer != null) {
            return currentServer;
        }

        sshServer.addCloseFutureListener(future -> closeSynchronizer.countDown());
        sshServer.start();

        return awaitableSshServer;
    }

    public void stop() {
        var sshServer = sshServerRef.getAndSet(null);
        if (sshServer != null) {
            try {
                sshServer.get().stop();
            } catch (IOException e) {
                throw new RuntimeException("Failed to stop SFTP server", e);
            }
        }
    }

    private SshServer createSshServer() {
        var server = ServerBuilder.builder()
            .fileSystemFactory(new AzureBlobSftpFileSystemFactory(username -> 
                createAzureSftpFileSystem(azureBlobFileSystem.apply(username), rootDir)
            ))
            .build();
        
        CoreModuleProperties.AUTH_TIMEOUT.set(server, Duration.ofMinutes(60));

        server.setPort(port);
        server.setSubsystemFactories(Collections.singletonList(createSftpSubsystem()));
        server.setCommandFactory(null);
        server.setShellFactory(null);
        server.setPasswordAuthenticator(new StaticPasswordAuthenticator(true));
        server.setKeyPairProvider(new ClassLoadableResourceKeyPairProvider(hostKeyResourcePaths));

        return server;
    }

    private SftpSubsystemFactory createSftpSubsystem() {
        return new SftpSubsystemFactory.Builder().build();
    }

    @SneakyThrows
    private FileSystem createAzureSftpFileSystem(FileSystem azureFileSystem, String rootDir) {
        return PosixEmulatorWrapperUtil.wrap(
            new RootedFileSystem(
                new RootedFileSystemProvider(),
                Files.createDirectories(azureFileSystem.getPath(rootDir).toAbsolutePath()),
                Map.of()
            )
        );
    }

    public void setAzureBlobFileSystem(Function<String, FileSystem> azureBlobFileSystem) {
        this.azureBlobFileSystem = Objects.requireNonNull(azureBlobFileSystem);
    }

    public void setPort(int port) {
        this.port = port;
    }

    public static interface Awaitable {
        void await() throws InterruptedException;
    }
    static interface AwaitableValue<T> extends Awaitable {
        T get();
    }

}
