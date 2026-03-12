package com.github.ghostofthecode.sftp.fs;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.FileSystem;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.WatchService;
import java.nio.file.attribute.UserPrincipalLookupService;
import java.nio.file.spi.FileSystemProvider;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

public class PosixEmulatingFileSystem extends FileSystem implements PosixEmulatingWrapper<FileSystem> {

        final FileSystem source;

        public PosixEmulatingFileSystem(FileSystem source) {
            this.source = PosixEmulatorWrapperUtil.unwrap(Objects.requireNonNull(source));
        }

        @Override
        public FileSystem wrapperRawValue() {
            return source;
        }

        @Override
        public FileSystemProvider provider() {
            return PosixEmulatorWrapperUtil.wrap(source.provider());
        }

        @Override
        public void close() throws IOException {
            source.close();
        }

        @Override
        public boolean isOpen() {
            return source.isOpen();
        }

        @Override
        public boolean isReadOnly() {
            return source.isReadOnly();
        }

        @Override
        public String getSeparator() {
            return source.getSeparator();
        }

        @Override
        public Iterable<Path> getRootDirectories() {
            return PosixEmulatorWrapperUtil.wrapIterable(source.getRootDirectories());
        }

        @Override
        public Iterable<FileStore> getFileStores() {
            return PosixEmulatorWrapperUtil.wrapIterable(source.getFileStores());
        }

        @Override
        public Set<String> supportedFileAttributeViews() {
            var withPosixEmulation = new HashSet<String>();
            withPosixEmulation.add("unix");
            withPosixEmulation.addAll(source.supportedFileAttributeViews());
            return withPosixEmulation;
        }

        @Override
        public Path getPath(String first, String... more) {
            return PosixEmulatorWrapperUtil.wrap(source.getPath(first, more).normalize());
        }

        @Override
        public PathMatcher getPathMatcher(String syntaxAndPattern) {
            return source.getPathMatcher(syntaxAndPattern);
        }

        @Override
        public UserPrincipalLookupService getUserPrincipalLookupService() {
            // TODO add POSIX emulation for user principal lookup service
            return source.getUserPrincipalLookupService();
        }

        @Override
        public WatchService newWatchService() throws IOException {
            // TODO maybe add POSIX emulation for watch service
            return source.newWatchService();
        }

        @Override
        public boolean equals(Object obj) {
            return super.equals(PosixEmulatorWrapperUtil.unwrap(obj));
        }
    }
