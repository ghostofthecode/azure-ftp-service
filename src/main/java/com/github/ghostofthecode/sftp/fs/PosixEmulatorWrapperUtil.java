package com.github.ghostofthecode.sftp.fs;

import java.nio.file.DirectoryStream;
import java.nio.file.FileStore;
import java.nio.file.FileSystem;
import java.nio.file.Path;
import java.nio.file.WatchKey;
import java.nio.file.spi.FileSystemProvider;
import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import com.github.ghostofthecode.sftp.mapper.WeakMapper;

import lombok.SneakyThrows;

public class PosixEmulatorWrapperUtil {

    final static WeakMapper<Object> realToWrapper = new WeakMapper<>();
    static {
        realToWrapper.startCleanupTask();
    }

    public static <T> List<T> wrapIterable(Iterable<T> rawItems) {
        return toStream(rawItems)
            .map(ri -> (T) wrap(ri))
            .toList();
    }

    public static PosixEmulatingFileSystem wrap(FileSystem fs) {
        return cast(wrap((Object) fs));
    }
    public static FileSystem unwrap(FileSystem fs) {
        return cast(unwrap((Object) fs));
    }

    public static PosixEmulatingFileSystemProvider wrap(FileSystemProvider provider) {
        return cast(wrap((Object) provider));
    }
    public static FileSystemProvider unwrap(FileSystemProvider provider) {
        return cast(unwrap((Object) provider));
    }

    public static PosixEmulatingPath wrap(Path path) {
        return cast(wrap((Object) path));
    }
    public static Path unwrap(Path path) {
        return cast(unwrap((Object) path));
    }

    public static PosixEmulatorFileStore wrap(FileStore fileStore) {
        return cast(wrap((Object) fileStore));
    }
    public static FileStore unwrap(FileStore fileStore) {
        return cast(unwrap((Object) fileStore));
    }

    public static PosixEmulatingWatchKey wrap(WatchKey watchKey) {
        return cast(wrap((Object) watchKey));
    }
    public static WatchKey unwrap(WatchKey watchKey) {
        return cast(unwrap((Object) watchKey));
    }

    public static PosixEmulatingDirectoryStream wrap(DirectoryStream<? extends Path> directoryStream) {
        return cast(wrap((Object) directoryStream));
    }
    public static DirectoryStream<Path> unwrap(DirectoryStream<? extends Path> directoryStream) {
        return cast(unwrap((Object) directoryStream));
    }

    static Object wrap(Object raw) {
        return processWrapUnwrap(raw, true);
    }
    static Object unwrap(Object wrapped) {
        return processWrapUnwrap(wrapped, false);
    }
    static Object processWrapUnwrap(Object input, boolean wrap) {
        if (input == null) {
            return null;
        }

        Class<?> rawClass, wrappedClass;
        if (input instanceof FileSystem) {
            rawClass = FileSystem.class;
            wrappedClass = PosixEmulatingFileSystem.class;
        } else if (input instanceof FileSystemProvider) {
            rawClass = FileSystemProvider.class;
            wrappedClass = PosixEmulatingFileSystemProvider.class;
        } else if (input instanceof Path) {
            rawClass = Path.class;
            wrappedClass = PosixEmulatingPath.class;
        } else if (input instanceof FileStore) {
            rawClass = FileStore.class;
            wrappedClass = PosixEmulatorFileStore.class;
        } else if (input instanceof WatchKey) {
            rawClass = WatchKey.class;
            wrappedClass = PosixEmulatingWatchKey.class;
        } else if (input instanceof DirectoryStream) {
            rawClass = DirectoryStream.class;
            wrappedClass = PosixEmulatingDirectoryStream.class;
        } else {
            throw new IllegalStateException("Unsupported input type: " + input.getClass());
        }

        if (wrap) {
            return wrappedClass.isInstance(input)
                ? input
                : realToWrapper.putIfAbsent(input, () -> createInstance(wrappedClass, rawClass, input));
        } else {
            return input instanceof PosixEmulatingWrapper w ? w.wrapperRawValue() : input;
        }
    }

    @SneakyThrows
    static Object createInstance(Class<?> wrapperClass, Class<?> rawClass, Object input) {
        return wrapperClass.getConstructor(rawClass).newInstance(input);
    }
    
    static <T> Stream<T> toStream(Iterable<T> iterable) {
        return StreamSupport.stream(iterable.spliterator(), false);
    }

    @SuppressWarnings("unchecked")
    static <T> T cast(Object src) {
        return (T) src;
    }
}