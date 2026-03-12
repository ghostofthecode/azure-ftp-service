package com.github.ghostofthecode.ftp;

import java.util.Objects;

import org.apache.ftpserver.ftplet.FileSystemFactory;
import org.apache.ftpserver.ftplet.FileSystemView;
import org.apache.ftpserver.ftplet.FtpException;
import org.apache.ftpserver.ftplet.User;

import com.azure.storage.blob.BlobContainerClient;
import com.github.ghostofthecode.blob.AzureBlobFileContainer;

public class AzureBlobFtpFileSystemFactory implements FileSystemFactory {

    private final String rootPrefix;
    private final BlobContainerClient blobContainerClient;

    public AzureBlobFtpFileSystemFactory(BlobContainerClient blobContainerClient, String rootPrefix) {
        this.blobContainerClient = Objects.requireNonNull(blobContainerClient);
        this.rootPrefix = Objects.requireNonNull(rootPrefix);
    }

    @Override
    public FileSystemView createFileSystemView(User user) throws FtpException {
        var blobFileContainer = new AzureBlobFileContainer(blobContainerClient, rootPrefix);
        blobFileContainer.init();

        return new AzureBlobFtpFileSystemView(user, blobFileContainer);
    }

}