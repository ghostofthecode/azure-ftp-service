package com.github.ghostofthecode.sftp.fs;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.SeekableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.file.AccessMode;
import java.nio.file.CopyOption;
import java.nio.file.DirectoryStream;
import java.nio.file.DirectoryStream.Filter;
import java.nio.file.FileStore;
import java.nio.file.FileSystem;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.FileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.spi.FileSystemProvider;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.azure.storage.blob.models.BlobErrorCode;
import com.azure.storage.blob.models.BlobStorageException;

public class PosixEmulatingFileSystemProvider extends FileSystemProvider implements PosixEmulatingWrapper<FileSystemProvider> {

    final FileSystemProvider source;

    public PosixEmulatingFileSystemProvider(FileSystemProvider source) {
        this.source = PosixEmulatorWrapperUtil.unwrap(Objects.requireNonNull(source));
    }

    @Override
    public FileSystemProvider wrapperRawValue() {
        return source;
    }

    @Override
    public String getScheme() {
        return source.getScheme();
    }

    @Override
    public FileSystem newFileSystem(URI uri, Map<String, ?> env) throws IOException {
        return PosixEmulatorWrapperUtil.wrap(source.newFileSystem(uri, env));
    }

    @Override
    public FileSystem getFileSystem(URI uri) {
        return PosixEmulatorWrapperUtil.wrap(source.getFileSystem(uri));
    }

    @Override
    public Path getPath(URI uri) {
        return PosixEmulatorWrapperUtil.wrap(source.getPath(uri).normalize());
    }

    @Override
    public SeekableByteChannel newByteChannel(Path path, Set<? extends OpenOption> options, FileAttribute<?>... attrs) throws IOException {
        return source.newByteChannel(PosixEmulatorWrapperUtil.unwrap(path), options, attrs);
    }

    @Override
    public FileChannel newFileChannel(Path path, Set<? extends OpenOption> options, FileAttribute<?>... attrs) throws IOException {
        return new SeekableByteChannel2FileChannel(newByteChannel(path, options, attrs));
    }

    @Override
    public InputStream newInputStream(Path path, OpenOption... options) throws IOException {
        return source.newInputStream(PosixEmulatorWrapperUtil.unwrap(path), options);
    }

    @Override
    public OutputStream newOutputStream(Path path, OpenOption... options) throws IOException {
        return source.newOutputStream(PosixEmulatorWrapperUtil.unwrap(path), options);
    }

    @Override
    public DirectoryStream<Path> newDirectoryStream(Path dir, Filter<? super Path> filter) throws IOException {
        return PosixEmulatorWrapperUtil.wrap(source.newDirectoryStream(
            PosixEmulatorWrapperUtil.unwrap(dir),
            p -> filter.accept(PosixEmulatorWrapperUtil.wrap(p))
        ));
    }

    @Override
    public void createDirectory(Path dir, FileAttribute<?>... attrs) throws IOException {
        source.createDirectory(PosixEmulatorWrapperUtil.unwrap(dir), attrs);
    }

    @Override
    public void delete(Path path) throws IOException {
        source.delete(PosixEmulatorWrapperUtil.unwrap(path));
    }

    @Override
    public void copy(Path source, Path target, CopyOption... options) throws IOException {
        this.source.copy(
            PosixEmulatorWrapperUtil.unwrap(source),
            PosixEmulatorWrapperUtil.unwrap(target),
            options
    );
    }

    @Override
    public void move(Path source, Path target, CopyOption... options) throws IOException {
        this.source.move(
            PosixEmulatorWrapperUtil.unwrap(source),
            PosixEmulatorWrapperUtil.unwrap(target),
            options
        );
    }

    @Override
    public boolean isSameFile(Path path, Path path2) throws IOException {
        return source.isSameFile(PosixEmulatorWrapperUtil.unwrap(path), PosixEmulatorWrapperUtil.unwrap(path2));
    }

    @Override
    public boolean isHidden(Path path) throws IOException {
        return source.isHidden(PosixEmulatorWrapperUtil.unwrap(path));
    }

    @Override
    public FileStore getFileStore(Path path) throws IOException {
        return PosixEmulatorWrapperUtil.wrap(source.getFileStore(PosixEmulatorWrapperUtil.unwrap(path)));
    }

    @Override
    public void checkAccess(Path path, AccessMode... modes) throws IOException {
        if (modes.length > 0) {
            return; // shortcut as azure does not support access modes
        }
        source.checkAccess(PosixEmulatorWrapperUtil.unwrap(path), modes);
    }

    @Override
    public <V extends FileAttributeView> V getFileAttributeView(Path path, Class<V> type, LinkOption... options) {
        // TODO add POSIX emulation
        return source.getFileAttributeView(PosixEmulatorWrapperUtil.unwrap(path), type, options);
    }

    @Override
    public <A extends BasicFileAttributes> A readAttributes(Path path, Class<A> type, LinkOption... options) throws IOException {
        // TODO add POSIX emulation
        try {
            return source.readAttributes(PosixEmulatorWrapperUtil.unwrap(path), type, options);
        } catch (IOException e) {
            throw remapAzureIOException(e);
        }
    }

    @Override
    public Map<String, Object> readAttributes(Path path, String attributes, LinkOption... options) throws IOException {
        try {
            var rawPath = PosixEmulatorWrapperUtil.unwrap(path);
            if (attributes.startsWith("unix:")) {
                var attrs = new HashMap<String, Object>();
                attrs.putAll(source.readAttributes(rawPath, "basic:*", options));
                attrs.put(
                    "permissions",
                    Set.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE,
                        PosixFilePermission.GROUP_READ,
                        PosixFilePermission.GROUP_WRITE,
                        PosixFilePermission.GROUP_EXECUTE,
                        PosixFilePermission.OTHERS_READ,
                        PosixFilePermission.OTHERS_WRITE,
                        PosixFilePermission.OTHERS_EXECUTE
                    )
                );
                return attrs;
            }
            // TODO basic
            // isVirtualDirectory=false
            // lastModifiedTime=2026-03-07T12:50:19Z
            // size=0
            // creationTime=2026-03-07T12:50:19Z
            // isSymbolicLink=false
            // isRegularFile=false
            // isOther=false
            // isDirectory=true

            // TODO unix
            // owner=root UnixUserPrincipals$User
            // lastAccessTime=2026-03-07T09:24:30.886931643Z FileTime
            // lastModifiedTime=2026-03-07T09:24:19.2172045Z FileTime
            // gid=0 Integer
            // creationTime=2026-02-17T20:23:03.556890086Z FileTime
            // isRegularFile=false Boolean
            // nlink=1 Integer
            // fileKey=(dev=62,ino=16325424) UnixFileKey
            // ino=16325424 Long
            // mode=16877 Integer
            // uid=0 Integer
            // size=23596 Long
            // dev=98 Long
            // isSymbolicLink=false Boolean
            // permissions=[GROUP_EXECUTE, OTHERS_EXECUTE, OWNER_READ, OTHERS_READ, OWNER_WRITE, OWNER_EXECUTE, GROUP_READ] Set<PosixFilePermission>
            // rdev=0 Long
            // ctime=2026-03-07T09:24:19.2172045Z FileTime
            // isOther=false Boolean
            // isDirectory=true Boolean
            // group=root UnixUserPrincipals$Group
            return source.readAttributes(rawPath, attributes, options);
        } catch (IOException e) {
            throw remapAzureIOException(e);
        }
    }

    private IOException remapAzureIOException(IOException e) {
        if (e.getCause() instanceof BlobStorageException blobException && blobException.getErrorCode() == BlobErrorCode.BLOB_NOT_FOUND) {
            return new NoSuchFileException("");

        }
        return e;
    }

    @Override
    public void setAttribute(Path path, String attribute, Object value, LinkOption... options) throws IOException {
        // TODO add POSIX emulation
        if (attribute.startsWith("unix:")) {
            return;
        }
        source.setAttribute(PosixEmulatorWrapperUtil.unwrap(path), attribute, value, options);
    }

    @Override
    public boolean equals(Object obj) {
        return source.equals(PosixEmulatorWrapperUtil.unwrap(obj));
    }
}

class SeekableByteChannel2FileChannel extends FileChannel  {

    final SeekableByteChannel source;

    public SeekableByteChannel2FileChannel(SeekableByteChannel source) {
        this.source = Objects.requireNonNull(source);
    }

    @Override
    public int read(ByteBuffer dst) throws IOException {
        return source.read(dst);
    }

    @Override
    public long read(ByteBuffer[] dsts, int offset, int length) throws IOException {
        throw new UnsupportedOperationException("Unimplemented method 'read'");
    }

    @Override
    public int write(ByteBuffer src) throws IOException {
        return source.write(src);
    }

    @Override
    public long write(ByteBuffer[] srcs, int offset, int length) throws IOException {
        throw new UnsupportedOperationException("Unimplemented method 'write'");
    }

    @Override
    public long position() throws IOException {
        return source.position();
    }

    @Override
    public FileChannel position(long newPosition) throws IOException {
        if (newPosition == source.position()) {
            return this;
        }
        source.position(newPosition);
        return this;
    }

    @Override
    public long size() throws IOException {
        return source.size();
    }

    @Override
    public FileChannel truncate(long size) throws IOException {
        source.truncate(size);
        return this;
    }

    @Override
    public void force(boolean metaData) throws IOException {
        // azure is always synced
    }

    @Override
    public long transferTo(long position, long count, WritableByteChannel target) throws IOException {
        throw new UnsupportedOperationException("Unimplemented method 'transferTo'");
    }

    @Override
    public long transferFrom(ReadableByteChannel src, long position, long count) throws IOException {
        throw new UnsupportedOperationException("Unimplemented method 'transferFrom'");
    }

    @Override
    public int read(ByteBuffer dst, long position) throws IOException {
        return withPosition(position, () -> source.read(dst));
    }
    @Override
    public int write(ByteBuffer src, long position) throws IOException {
        return withPosition(position, () -> source.write(src));
    }
    private int withPosition(long position, IOSupplier<Integer> action) throws IOException {
        var oldPosition = source.position(); // TODO atomicity check
        try {
            source.position(position);
            return action.get();
        } finally {
            source.position(oldPosition);
        }
    }
    interface IOSupplier<T> {
        T get() throws IOException;
    }

    @Override
    public MappedByteBuffer map(MapMode mode, long position, long size) throws IOException {
        throw new UnsupportedOperationException("Unimplemented method 'map'");
    }

    @Override
    public FileLock lock(long position, long size, boolean shared) throws IOException {
        throw new UnsupportedOperationException("Unimplemented method 'lock'");
    }

    @Override
    public FileLock tryLock(long position, long size, boolean shared) throws IOException {
        throw new UnsupportedOperationException("Unimplemented method 'tryLock'");
    }

    @Override
    protected void implCloseChannel() throws IOException {
        source.close();
    }

}