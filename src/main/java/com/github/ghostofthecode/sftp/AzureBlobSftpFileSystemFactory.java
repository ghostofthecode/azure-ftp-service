package com.github.ghostofthecode.sftp;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Function;

import org.apache.sshd.common.file.FileSystemFactory;
import org.apache.sshd.common.session.SessionContext;

public class AzureBlobSftpFileSystemFactory implements FileSystemFactory {

    final Function<String, FileSystem> azureFsSource;

    public AzureBlobSftpFileSystemFactory(Function<String, FileSystem> azureFsSource) {
        this.azureFsSource = Objects.requireNonNull(azureFsSource);
    }

    @Override
    public Path getUserHomeDir(SessionContext session) throws IOException {
        return azureFsSource.apply(session.getUsername()).getPath("/");
    }

    @Override
    public FileSystem createFileSystem(SessionContext session) throws IOException {
        return azureFsSource.apply(session.getUsername());
    }
    
}
