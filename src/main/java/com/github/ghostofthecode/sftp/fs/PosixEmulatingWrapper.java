package com.github.ghostofthecode.sftp.fs;

public interface PosixEmulatingWrapper<T> {
    T wrapperRawValue();
}