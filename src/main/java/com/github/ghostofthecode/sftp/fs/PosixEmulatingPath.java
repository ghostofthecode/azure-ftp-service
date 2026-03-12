package com.github.ghostofthecode.sftp.fs;

import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.WatchEvent.Kind;
import java.nio.file.WatchEvent.Modifier;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.Objects;

public class PosixEmulatingPath implements Path, PosixEmulatingWrapper<Path> {

    final Path source;

    public PosixEmulatingPath(Path source) {
        this.source = PosixEmulatorWrapperUtil.unwrap(Objects.requireNonNull(source));
    }

    @Override
    public Path wrapperRawValue() {
        return source;
    }

    @Override
    public FileSystem getFileSystem() {
        return PosixEmulatorWrapperUtil.wrap(source.getFileSystem());
    }

    @Override
    public boolean isAbsolute() {
        return source.isAbsolute();
    }

    @Override
    public Path getRoot() {
        return PosixEmulatorWrapperUtil.wrap(source.getRoot());
    }

    @Override
    public Path getFileName() {
        return PosixEmulatorWrapperUtil.wrap(source.getFileName());
    }

    @Override
    public Path getParent() {
        return PosixEmulatorWrapperUtil.wrap(source.getParent());
    }

    @Override
    public int getNameCount() {
        return source.getNameCount();
    }

    @Override
    public Path getName(int index) {
        return PosixEmulatorWrapperUtil.wrap(source.getName(index));
    }

    @Override
    public Path subpath(int beginIndex, int endIndex) {
        return PosixEmulatorWrapperUtil.wrap(source.subpath(beginIndex, endIndex));
    }

    @Override
    public boolean startsWith(Path other) {
        return source.startsWith(PosixEmulatorWrapperUtil.unwrap(other));
    }

    @Override
    public boolean endsWith(Path other) {
        return source.endsWith(PosixEmulatorWrapperUtil.unwrap(other));
    }

    @Override
    public Path normalize() {
        return PosixEmulatorWrapperUtil.wrap(source.normalize());
    }

    @Override
    public Path resolve(Path other) {
        return PosixEmulatorWrapperUtil.wrap(source.resolve(PosixEmulatorWrapperUtil.unwrap(other)));
    }

    @Override
    public Path relativize(Path other) {
        return PosixEmulatorWrapperUtil.wrap(source.relativize(PosixEmulatorWrapperUtil.unwrap(other)));
    }

    @Override
    public URI toUri() {
        return source.toUri();
    }

    @Override
    public Path toAbsolutePath() {
        return PosixEmulatorWrapperUtil.wrap(source.toAbsolutePath());
    }

    @Override
    public Path toRealPath(LinkOption... options) throws IOException {
        return PosixEmulatorWrapperUtil.wrap(source.toRealPath(options));
    }

    @Override
    public WatchKey register(WatchService watcher, Kind<?>[] events, Modifier... modifiers) throws IOException {
        return source.register(watcher, events, modifiers);
    }

    @Override
    public int compareTo(Path other) {
        return source.compareTo(PosixEmulatorWrapperUtil.unwrap(other));
    }

    @Override
    public boolean equals(Object obj) {
        return super.equals(PosixEmulatorWrapperUtil.unwrap(obj));
    }

    @Override
    public String toString() {
        return source.toString();
    }
}