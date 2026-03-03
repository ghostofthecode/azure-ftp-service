package com.github.ghostofthecode.ftp;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.apache.ftpserver.ftplet.FtpFile;
import org.apache.ftpserver.ftplet.User;

import com.azure.storage.blob.models.BlobProperties;
import com.github.ghostofthecode.blob.AzureBlobFile;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class AzureBlobFtpFile implements FtpFile {

    final AzureBlobFile blobFile;
    final User user;

    public AzureBlobFtpFile(AzureBlobFile blobFile, User user) {
        this.blobFile = Objects.requireNonNull(blobFile);
        this.user = Objects.requireNonNull(user);
    }


    @Override
    public String getAbsolutePath() {
        return blobFile.getFullName();
    }

    @Override
    public String getName() {
        return blobFile.isRoot() ? blobFile.getFullName() : blobFile.getName();
    }

    @Override
    public boolean isHidden() {
        return false;
    }

    @Override
    public boolean isDirectory() {
        return blobFile.isDirectory();
    }

    @Override
    public boolean isFile() {
        return blobFile.isFile();
    }

    @Override
    public boolean doesExist() {
        return blobFile.exists();
    }

    @Override
    public boolean isReadable() {
        return true;
    }

    @Override
    public boolean isWritable() {
        return isRemovable();
    }

    @Override
    public boolean isRemovable() {
        return !blobFile.isRoot();
    }

    @Override
    public String getOwnerName() {
        return user.getName();
    }

    @Override
    public String getGroupName() {
        return user.getName();
    }

    @Override
    public int getLinkCount() {
        return 1;
    }

    @Override
    public long getLastModified() {
        return blobFile.getProperties()
            .map(p -> p.getLastModified().toEpochSecond() * 1000)
            .orElse(0L);
    }

    @Override
    public boolean setLastModified(long time) {
        return false;
    }

    @Override
    public long getSize() {
        return blobFile.getProperties()
            .map(BlobProperties::getBlobSize)
            .orElse(0L);
    }

    @Override
    public AzureBlobFile getPhysicalFile() {
        return blobFile;
    }

    @Override
    public boolean mkdir() {
        return successToBoolean(
            () -> blobFile.makeDirectory(),
            e -> "Error creating directory {}: {}".formatted(getAbsolutePath(), e.getMessage())
        );
    }

    @Override
    public boolean delete() {
        return successToBoolean(
            () -> blobFile.delete(),
            e -> "Error deleting file {}: {}".formatted(getAbsolutePath(), e.getMessage())
        );
    }

    @Override
    public boolean move(FtpFile destination) {
        return successToBoolean(
            () -> blobFile.move(((AzureBlobFtpFile) destination).getPhysicalFile()),
            e -> "Error moving file {} to {}: {}".formatted(getAbsolutePath(), destination.getAbsolutePath(), e.getMessage())
        );
    }

    private boolean successToBoolean(Runnable action, Function<Exception, String> errorMessage) {
        return successToBoolean(
            () -> {
                action.run();
                return true;
            },
            errorMessage
        );
    }

    private boolean successToBoolean(Supplier<Boolean> action, Function<Exception, String> errorMessage) {
        try {
            return action.get();
        } catch (Exception e) {
            log.error(errorMessage.apply(e), e);
            return false;
        }
    }

    @Override
    public List<? extends FtpFile> listFiles() {
        return listFilesAsStream().toList();
    }

    private Stream<AzureBlobFtpFile> listFilesAsStream() {
        return blobFile.listChildrenFilesAsStream()
            .map(blob -> new AzureBlobFtpFile(blob, user));
    }

    @Override
    public OutputStream createOutputStream(long offset) throws IOException {
        return blobFile.createOutputStream();
    }

    @Override
    public InputStream createInputStream(long offset) throws IOException {
        return blobFile.createInputStream();
    }
    
    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;

        var that = (AzureBlobFtpFile) obj;
        return this.blobFile.equals(that.blobFile);
    }
}