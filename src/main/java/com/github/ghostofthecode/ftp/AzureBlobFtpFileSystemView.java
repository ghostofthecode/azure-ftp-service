package com.github.ghostofthecode.ftp;

import java.util.Objects;

import org.apache.ftpserver.ftplet.FileSystemView;
import org.apache.ftpserver.ftplet.FtpFile;
import org.apache.ftpserver.ftplet.User;

import com.github.ghostofthecode.blob.AzureBlobFileContainer;

public class AzureBlobFtpFileSystemView implements FileSystemView {

    static final String ROOT_PATH = "/";

    final AzureBlobFileContainer fileContainer;
    final User user;

    volatile String workingDirectory = ROOT_PATH; // TODO check what if to have empty root workingdirectory

    public AzureBlobFtpFileSystemView(User user, AzureBlobFileContainer fileContainer) {
        this.user = Objects.requireNonNull(user);
        this.fileContainer = Objects.requireNonNull(fileContainer);
    }

    @Override
    public FtpFile getHomeDirectory() {
        return resolveFile(ROOT_PATH);
    }

    @Override
    public FtpFile getWorkingDirectory() {
        return resolveFile(workingDirectory);
    }

    @Override
    public boolean changeWorkingDirectory(String dir) {
        var targetDir = resolveFile(dir);
        if (targetDir.isDirectory()) {
            workingDirectory = targetDir.getAbsolutePath();
            return true;
        }
        return false;
    }

    @Override
    public FtpFile getFile(String file) {
        return resolveFile(file);
    }

    @Override
    public boolean isRandomAccessible() {
        return false;
    }

    private AzureBlobFtpFile resolveFile(String path) {
        return new AzureBlobFtpFile(
            fileContainer.getRootFile().resolveFile(workingDirectory).resolveFile(path),
            user
        );
    }

    @Override
    public void dispose() { }

}
