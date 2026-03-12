package com.github.ghostofthecode.sftp;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.Path;
import java.util.Objects;

import org.apache.sshd.common.file.FileSystemFactory;
import org.apache.sshd.common.session.SessionContext;

public class AzureBlobSftpFileSystemFactory implements FileSystemFactory {

    final FileSystem azureFs;

    public AzureBlobSftpFileSystemFactory(FileSystem azureFs) {
        this.azureFs = Objects.requireNonNull(azureFs);
    }

    @Override
    public Path getUserHomeDir(SessionContext session) throws IOException {
        return azureFs.getPath("/");
    }

    @Override
    public FileSystem createFileSystem(SessionContext session) throws IOException {
        return azureFs;
    }
    
}
