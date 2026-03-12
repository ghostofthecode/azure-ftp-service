package com.github.ghostofthecode.sftp.fs;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.attribute.FileAttributeView;
import java.nio.file.attribute.FileStoreAttributeView;
import java.util.Objects;

public class PosixEmulatorFileStore extends FileStore {

    final FileStore source;

    public PosixEmulatorFileStore(FileStore source) {
        this.source = PosixEmulatorWrapperUtil.unwrap(Objects.requireNonNull(source));
    }

    @Override
    public String name() {
        return source.name();
    }

    @Override
    public String type() {
        return source.type();
    }

    @Override
    public boolean isReadOnly() {
        return source.isReadOnly();
    }

    @Override
    public long getTotalSpace() throws IOException {
        return source.getTotalSpace();
    }

    @Override
    public long getUsableSpace() throws IOException {
        return source.getUsableSpace();
    }

    @Override
    public long getUnallocatedSpace() throws IOException {
        return source.getUnallocatedSpace();
    }

    @Override
    public boolean supportsFileAttributeView(Class<? extends FileAttributeView> type) {
        // TODO add POSIX emulation for file attribute views
        return source.supportsFileAttributeView(type);
    }

    @Override
    public boolean supportsFileAttributeView(String name) {
        // TODO add POSIX emulation for file attribute views
        return source.supportsFileAttributeView(name);
    }

    @Override
    public <V extends FileStoreAttributeView> V getFileStoreAttributeView(Class<V> type) {
        // TODO add POSIX emulation for file attribute views
        return source.getFileStoreAttributeView(type);
    }

    @Override
    public Object getAttribute(String attribute) throws IOException {
        // TODO add POSIX emulation for file attribute views
        return source.getAttribute(attribute);
    }

    @Override
    public boolean equals(Object obj) {
        return super.equals(PosixEmulatorWrapperUtil.unwrap(obj));
    }
}