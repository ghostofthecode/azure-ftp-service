package com.github.ghostofthecode;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.net.URI;
import java.net.URISyntaxException;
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
import java.nio.file.FileSystems;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.WatchEvent;
import java.nio.file.WatchEvent.Kind;
import java.nio.file.WatchEvent.Modifier;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.Watchable;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.FileAttributeView;
import java.nio.file.attribute.FileStoreAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.UserPrincipalLookupService;
import java.nio.file.spi.FileSystemProvider;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import org.apache.ftpserver.DataConnectionConfigurationFactory;
import org.apache.ftpserver.FtpServer;
import org.apache.ftpserver.FtpServerFactory;
import org.apache.ftpserver.ftplet.FtpException;
import org.apache.ftpserver.listener.ListenerFactory;
import org.apache.ftpserver.usermanager.ClearTextPasswordEncryptor;
import org.apache.ftpserver.usermanager.PropertiesUserManagerFactory;
import org.apache.sshd.common.file.root.RootedFileSystem;
import org.apache.sshd.common.file.root.RootedFileSystemProvider;
import org.apache.sshd.common.keyprovider.ClassLoadableResourceKeyPairProvider;
import org.apache.sshd.core.CoreModuleProperties;
import org.apache.sshd.server.ServerBuilder;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.auth.password.StaticPasswordAuthenticator;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;

import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.blob.BlobServiceVersion;
import com.azure.storage.blob.models.BlobErrorCode;
import com.azure.storage.blob.models.BlobStorageException;
import com.azure.storage.blob.nio.AzureFileSystem;
import com.azure.storage.common.StorageSharedKeyCredential;
import com.github.ghostofthecode.ftp.AzureBlobFtpFileSystemFactory;
import com.github.ghostofthecode.sftp.AzureBlobSftpFileSystemFactory;

public class Main {

    public static void main(String[] args) throws FtpException, IOException, URISyntaxException, InterruptedException {
        // var blobFs = createAzureBlobFileSystem();
        // var attrs = Files.readAttributes(blobFs.getPath("/qwe2"), "basic:*");
        // System.out.println(attrs);

        var closeSynchronizer = new CountDownLatch(1);

        var sftpServer = createSshServer();
        sftpServer.addCloseFutureListener(future -> closeSynchronizer.countDown());
        sftpServer.start();
        closeSynchronizer.await();

        // createFtpServer(createBlobServiceClient()).start();
    }

    static SshServer createSshServer() throws IOException, URISyntaxException {
        var server = ServerBuilder.builder()
            .fileSystemFactory(new AzureBlobSftpFileSystemFactory(createAzureBlobFileSystem()))
            .build();
        
        CoreModuleProperties.AUTH_TIMEOUT.set(server, Duration.ofMinutes(60));

        server.setPort(1234);
        server.setSubsystemFactories(Collections.singletonList(createSftpSubsystem()));
        server.setCommandFactory(null);
        server.setShellFactory(null);
        server.setPasswordAuthenticator(new StaticPasswordAuthenticator(true));
        server.setKeyPairProvider(new ClassLoadableResourceKeyPairProvider(Arrays.asList(
            "sshd/ssh_host_ecdsa_key",
            "sshd/ssh_host_ed25519_key",
            "sshd/ssh_host_rsa_key"
        )));

        return server;
    }
    static SftpSubsystemFactory createSftpSubsystem() {
        return new SftpSubsystemFactory.Builder()
            .build();
    }

    static FileSystem createAzureBlobFileSystem() throws IOException, URISyntaxException {
        Map<String, Object> config = new HashMap<>();
        config.put(
            AzureFileSystem.AZURE_STORAGE_SHARED_KEY_CREDENTIAL,
            new StorageSharedKeyCredential("devstoreaccount1", "Eby8vdM02xNOcqFlqUwJPLlmEtlCDXJ1OUzFT50uSRZ6IFsuFq2UVErCz4I6tq/K1SZFPTOtr/KBHBeksoGMGw==")
        );
        config.put(AzureFileSystem.AZURE_STORAGE_FILE_STORES, "test-container");
        
        var blobFileSystem = FileSystems.newFileSystem(
            new URI("azb://test-dir?endpoint=http://azurite:10000/devstoreaccount1"), config
        );

        return PosixEmulatorWrapperUtil.wrap(
            new RootedFileSystem(new RootedFileSystemProvider(), blobFileSystem.getPath("/qwe").toAbsolutePath(), Map.of())
        );
    }

    static class PosixEmulatingFileSystem extends FileSystem implements PosixEmulatingWrapper<FileSystem> {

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

    static class PosixEmulatorFileStore extends FileStore {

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

    static class PosixEmulatingFileSystemProvider extends FileSystemProvider implements PosixEmulatingWrapper<FileSystemProvider> {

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
            // TODO add POSIX emulation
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

    static class PosixEmulatingDirectoryStream implements DirectoryStream<Path>, PosixEmulatingWrapper<DirectoryStream<Path>> {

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

    static class PosixEmulatingPath implements Path, PosixEmulatingWrapper<Path> {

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

    static class PosixEmulatingWatchKey implements WatchKey, PosixEmulatingWrapper<WatchKey> {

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

    static class SeekableByteChannel2FileChannel extends FileChannel  {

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
            if (newPosition == source.position()) { // TODO validate channel mode read/write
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
            var oldPosition = source.position(); // TODO atomicity check
            try {
                return source.read(dst);
            } finally {
                source.position(oldPosition);
            }
        }

        @Override
        public int write(ByteBuffer src, long position) throws IOException {
            var oldPosition = source.position(); // TODO atomicity check
            try {
                return source.write(src);
            } finally {
                source.position(oldPosition);
            }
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

    static interface PosixEmulatingWrapper<T> {
        T wrapperRawValue();
    }

    static class PosixEmulatorWrapperUtil {
        static <T> List<T> wrapIterable(Iterable<T> rawItems) {
            return toStream(rawItems)
                .map(ri -> (T) wrap(ri))
                .toList();
        }

        static PosixEmulatingFileSystem wrap(FileSystem fs) {
            return cast(wrap((Object) fs));
        }
        static FileSystem unwrap(FileSystem fs) {
            return cast(unwrap((Object) fs));
        }

        static PosixEmulatingFileSystemProvider wrap(FileSystemProvider provider) {
            return cast(wrap((Object) provider));
        }
        static FileSystemProvider unwrap(FileSystemProvider provider) {
            return cast(unwrap((Object) provider));
        }

        static PosixEmulatingPath wrap(Path path) {
            return cast(wrap((Object) path));
        }
        static Path unwrap(Path path) {
            return cast(unwrap((Object) path));
        }

        static PosixEmulatorFileStore wrap(FileStore fileStore) {
            return cast(wrap((Object) fileStore));
        }
        static FileStore unwrap(FileStore fileStore) {
            return cast(unwrap((Object) fileStore));
        }

        static PosixEmulatingWatchKey wrap(WatchKey watchKey) {
            return cast(wrap((Object) watchKey));
        }
        static WatchKey unwrap(WatchKey watchKey) {
            return cast(unwrap((Object) watchKey));
        }

        static PosixEmulatingDirectoryStream wrap(DirectoryStream<? extends Path> directoryStream) {
            return cast(wrap((Object) directoryStream));
        }
        static DirectoryStream<Path> unwrap(DirectoryStream<? extends Path> directoryStream) {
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
                if (wrappedClass.isInstance(input)) return input;
                try {
                    return wrappedClass.getConstructor(rawClass).newInstance(input);
                } catch (InstantiationException | IllegalAccessException | IllegalArgumentException
                        | InvocationTargetException | NoSuchMethodException | SecurityException e) {
                    throw new RuntimeException(e.getMessage(), e);
                }
            } else {
                return input instanceof PosixEmulatingWrapper w ? w.wrapperRawValue() : input;
            }
        }
        
        static <T> Stream<T> toStream(Iterable<T> iterable) {
            return StreamSupport.stream(iterable.spliterator(), false);
        }

        @SuppressWarnings("unchecked")
        static <T> T cast(Object src) {
            return (T) src;
        }
    }

    static BlobServiceClient createBlobServiceClient() {
        return new BlobServiceClientBuilder()
            .connectionString("DefaultEndpointsProtocol=http;AccountName=devstoreaccount1;AccountKey=Eby8vdM02xNOcqFlqUwJPLlmEtlCDXJ1OUzFT50uSRZ6IFsuFq2UVErCz4I6tq/K1SZFPTOtr/KBHBeksoGMGw==;BlobEndpoint=http://azurite:10000/devstoreaccount1;")
            .serviceVersion(BlobServiceVersion.V2025_11_05)
            .buildClient();
    }

    static FtpServer createFtpServer(BlobServiceClient blobServiceClient) {
        var ftpServerFactory = new FtpServerFactory();

        var userManagerFactory = new PropertiesUserManagerFactory();
        userManagerFactory.setFile(new File("users.properties"));
        userManagerFactory.setPasswordEncryptor(new ClearTextPasswordEncryptor());
        ftpServerFactory.setUserManager(userManagerFactory.createUserManager());

        var dataConnectionConfigFactory = new DataConnectionConfigurationFactory();
        dataConnectionConfigFactory.setPassiveAddress("127.0.0.1");
        dataConnectionConfigFactory.setPassiveExternalAddress("127.0.0.1");
        dataConnectionConfigFactory.setPassivePorts("1555");
        dataConnectionConfigFactory.setActiveEnabled(false);

        var listenerFactory = new ListenerFactory();
        listenerFactory.setPort(1234);
        listenerFactory.setDataConnectionConfiguration(dataConnectionConfigFactory.createDataConnectionConfiguration());
        ftpServerFactory.addListener("default", listenerFactory.createListener());

        ftpServerFactory.setFileSystem(new AzureBlobFtpFileSystemFactory(initContainer(blobServiceClient), "ftproot"));

        return ftpServerFactory.createServer();
    }

    private static BlobContainerClient initContainer(BlobServiceClient blobServiceClient) {
        var containerClient = blobServiceClient.getBlobContainerClient("test-container");
        containerClient.createIfNotExists();
        return containerClient;
    }

}
