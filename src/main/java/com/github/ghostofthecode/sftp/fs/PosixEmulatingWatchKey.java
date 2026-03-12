package com.github.ghostofthecode.sftp.fs;

import java.nio.file.Path;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.Watchable;
import java.util.List;
import java.util.Objects;

public class PosixEmulatingWatchKey implements WatchKey, PosixEmulatingWrapper<WatchKey> {

    final WatchKey source;

    public PosixEmulatingWatchKey(WatchKey source) {
        this.source = PosixEmulatorWrapperUtil.unwrap(Objects.requireNonNull(source));
    }

    @Override
    public WatchKey wrapperRawValue() {
        return source;
    }

    @Override
    public boolean isValid() {
        return source.isValid();
    }

    @Override
    public List<WatchEvent<?>> pollEvents() {
        return source.pollEvents();
    }

    @Override
    public boolean reset() {
        return source.reset();
    }

    @Override
    public void cancel() {
        source.cancel();
    }

    @Override
    public Watchable watchable() {
        return PosixEmulatorWrapperUtil.wrap((Path) source.watchable());
    }

    @Override
    public boolean equals(Object obj) {
        return super.equals(PosixEmulatorWrapperUtil.unwrap(obj));
    }
}