package com.github.ghostofthecode.sftp.fs;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Objects;

public class PosixEmulatingDirectoryStream implements DirectoryStream<Path>, PosixEmulatingWrapper<DirectoryStream<Path>> {

    final DirectoryStream<Path> source;

    public PosixEmulatingDirectoryStream(DirectoryStream<Path> source) {
        this.source = PosixEmulatorWrapperUtil.unwrap(Objects.requireNonNull(source));
    }

    @Override
    public DirectoryStream<Path> wrapperRawValue() {
        return source;
    }

    @Override
    public Iterator<Path> iterator() {
        var sourceIterator = source.iterator();

        return new Iterator<Path>() {
            @Override
            public boolean hasNext() {
                return sourceIterator.hasNext();
            }
            @Override
            public Path next() {
                return PosixEmulatorWrapperUtil.wrap(sourceIterator.next());
            }
        };
    }

    @Override
    public void close() throws IOException {
        source.close();
    }
}