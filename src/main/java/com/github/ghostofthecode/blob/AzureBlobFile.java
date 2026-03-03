package com.github.ghostofthecode.blob;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Spliterators;
import java.util.concurrent.CountDownLatch;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import com.azure.core.util.Context;
import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.models.BlobErrorCode;
import com.azure.storage.blob.models.BlobProperties;
import com.azure.storage.blob.models.BlobRequestConditions;
import com.azure.storage.blob.models.BlobStorageException;
import com.azure.storage.blob.models.CopyStatusType;
import com.azure.storage.blob.models.DeleteSnapshotsOptionType;
import com.azure.storage.blob.options.BlobParallelUploadOptions;
import com.azure.storage.common.implementation.Constants;

public class AzureBlobFile {

    private static final String METADATA_FOLDER_MARKER_KEY = "is_folder";
    private static final String METADATA_FOLDER_MARKER_VALUE = "true";
    private static final String ROOT_PATH = "/";

    private final BlobClient blobFile;
    private final String fullName;
    private final String rootPrefix;

    AzureBlobFile(String rootPrefix, String localName, BlobContainerClient blobContainerClient) {
        this.rootPrefix = Objects.requireNonNull(rootPrefix);
        this.fullName = Objects.requireNonNull(localName);
        this.blobFile = Objects.requireNonNull(blobContainerClient.getBlobClient(rootPrefix + localName));
    }

    /**
     * Creates a directory represented by this blob. Since Azure Blob Storage doesn't have real directories,
     * we create an empty blob with specific metadata to mark it as a directory.
     */
    public void makeDirectory() {
        var parent = getParent();

        if (isRoot() || parent.isDirectory()) {
            blobFile.uploadWithResponse(
                new BlobParallelUploadOptions(new ByteArrayInputStream(new byte[0]))
                    .setRequestConditions(new BlobRequestConditions().setIfNoneMatch(Constants.HeaderConstants.ETAG_WILDCARD))
                    .setMetadata(Map.of(METADATA_FOLDER_MARKER_KEY, "true")),
                null,
                Context.NONE
            );
        } else {
            throw new IllegalStateException("Parent directory %s does not exist".formatted(parent.getFullName()));
        }
    }

    /**
     * Checks if this blob represents a directory. Since Azure Blob Storage doesn't have real directories,
     * we check for specific metadata to determine if it's a directory.
     * @return true if the underlying blob exists and has metadata marking it as a directory, false otherwise
     */
    public boolean isDirectory() {
        return getProperties()
            .map(p -> p.getMetadata().getOrDefault(METADATA_FOLDER_MARKER_KEY, "").equals(METADATA_FOLDER_MARKER_VALUE))
            .orElse(false);
    }

    /**
     * Checks if this blob represents a file. Since Azure Blob Storage doesn't have real directories,
     * we check for specific metadata to determine if it's a file (i.e. exists and does not have directory marker metadata).
     * @return true if the underlying blob exists and does not have metadata marking it as a directory, false otherwise 
     */
    public boolean isFile() {
        return getProperties()
            .map(p -> !p.getMetadata().getOrDefault(METADATA_FOLDER_MARKER_KEY, "default").equals(METADATA_FOLDER_MARKER_VALUE))
            .orElse(false);
    }

    /**
     * Gets properties of the underlying blob, or returns empty if blob does not exist
     * @return properties of the underlying blob, or empty if blob does not exist
     */
    public Optional<BlobProperties> getProperties() {
        return Optional.ofNullable(ifBlobExistsOrDefault(
            () -> blobFile.getProperties(),
            null
        ));
    }

    public void move(AzureBlobFile destination) {
        if (!rootPrefix.equals(destination.rootPrefix)) {
            // TODO extend if need arises
            throw new IllegalArgumentException("Cannot move blob file to a different file container");
        }

        if (getFullName().equals(destination.getFullName())) {
            return;
        }
        if (!destination.getParent().isDirectory()) {
            throw new IllegalStateException("Destination file %s has non-existing parent directory %s".formatted(
                destination.getFullName(),
                destination.getParent().getFullName()
            ));
        }
        validateNotRootDirectory();
        destination.validateNotRootDirectory();

        var copyResult = destination.blobFile
            .beginCopy(blobFile.getBlobUrl(), Duration.ofMillis(300))
            .waitForCompletion().getValue();
        if (copyResult.getCopyStatus() != CopyStatusType.SUCCESS) {
            throw new IllegalStateException("Failed to copy blob {} to {}. Status: {}, ErrorMessage: {}".formatted(
                fullName, destination.fullName,
                copyResult.getCopyStatus(),
                copyResult.getError()
            ));
        }

        listChildrenFilesAsStream()
            .forEach(sourceChild -> sourceChild.move(destination.resolveFile(sourceChild.getName())));
        
        delete();
    }

    public boolean delete() {
        validateNotRootDirectory();

        listChildrenFilesAsStream().forEach(AzureBlobFile::delete);
        return blobFile.deleteIfExistsWithResponse(
            DeleteSnapshotsOptionType.INCLUDE,
            new BlobRequestConditions(),
            null,
            Context.NONE
        ).getValue();
    }

    void validateNotRootDirectory() {
        if (isRoot()) {
            throw new IllegalStateException("Cannot operate on root directory");
        }
    }

    public Stream<AzureBlobFile> listChildrenFilesAsStream() {
        var containerClient = blobFile.getContainerClient();
        return toStream(
            containerClient
                .listBlobsByHierarchy(rootPrefix + AzureBlobFiileNameUtil.resolveDirectoryName("", fullName))
        )
        .filter(blobItem -> !blobItem.getName().endsWith(ROOT_PATH))
        .map(blobItem -> new AzureBlobFile(
            rootPrefix,
            extractBlobLocalName(blobItem.getName(), rootPrefix),
            containerClient
        ));
    }

    public OutputStream createOutputStream() throws IOException {
        var synchronizer = new CountDownLatch(1);

        PipedInputStream pipedInputStream = new PipedInputStream() {
            @Override
            public void close() throws IOException {
                super.close();
                synchronizer.countDown();
            }
        };
        PipedOutputStream pipedOutputStream = new PipedOutputStream(pipedInputStream) {
            @Override
            public void close() throws IOException {
                super.close();
                try {
                    synchronizer.await(); // TODO implement timeout
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Thread was interrupted while waiting for piped input stream to be consumed", e);
                }
            }
        };

        Thread.ofVirtual().start(() -> {
            try (pipedInputStream) {
                blobFile.upload(pipedInputStream, true);
            } catch (IOException e) {
                throw new RuntimeException("Error uploading blob {}: {}".formatted(fullName, e.getMessage()), e);
            }
        });

        return pipedOutputStream;
    }

    public InputStream createInputStream() throws IOException {
        PipedInputStream pipedInputStream = new PipedInputStream();
        PipedOutputStream pipedOutputStream = new PipedOutputStream(pipedInputStream);

        Thread.ofVirtual().start(() -> {
            try (pipedOutputStream) {
                blobFile.downloadStreamWithResponse(
                    pipedOutputStream,
                    null,
                    null,
                    null,
                    false,
                    null,
                    null
                );
            } catch (IOException e) {
                throw new RuntimeException("Error downloading blob {}: {}".formatted(fullName, e.getMessage()), e);
            }
        });

        return pipedInputStream;
    }
    
    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;

        var that = (AzureBlobFile) obj;
        return fullName.equals(that.fullName) && rootPrefix.equals(that.rootPrefix);
    }

    public boolean isRoot() {
        return ROOT_PATH.equals(fullName);
    }

    /**
     * Returns the name of the blob relative to the root prefix.
     * For example, if root prefix is "ftp-root" and blob name is "ftp-root/dir1/file.txt",
     * then local name will be "/dir1/file.txt"
     * @return local name of the blob relative to the root prefix, always starts with /
     */
    public String getFullName() {
        return fullName;
    }

    public String getName() {
        var nameParts = AzureBlobFiileNameUtil.resolvePathParts(fullName);
        return nameParts.isEmpty() ? "" : nameParts.get(nameParts.size() - 1);
    }

    /**
     * Checks if the underlying blob objecty exists
     * @return true if blob exists, false otherwise
     */
    public boolean exists() {
        return blobFile.exists();
    }

    /**
     * Returns the parent directory of this blob. If this blob is at the root level, returns itself.
     * @return parent directory of this blob, or itself if it's at the root level
     */
    public AzureBlobFile getParent() {
        return resolveFile("../");
    }

    /**
     * Resolves the given name against this blob's local name and returns the corresponding AzureBlobFile.
     * @param name relative or absolute name to resolve. If it starts with a separator,
     * it's considered absolute to the root prefix, otherwise it's considered relative to this blob's local name.
     * @return resolved AzureBlobFile corresponding to the given name or itself if the resolved name is the same as this blob's local name
     */
    public AzureBlobFile resolveFile(String name) {
        var targetName = AzureBlobFiileNameUtil.resolveFileName(fullName, name);
        return targetName.equals(fullName)
            ? this
            : new AzureBlobFile(
                rootPrefix,
                targetName,
                blobFile.getContainerClient()
            );
    }

    private String extractBlobLocalName(String fullName, String rootPrefix) {
        if (!fullName.startsWith(rootPrefix)) {
            throw new IllegalStateException("Blob name %s must start with root prefix: %s".formatted(fullName, rootPrefix));
        }
        return fullName.substring(rootPrefix.length());
    }

    private static <T> Stream<T> toStream(Iterable<T> source) {
        return StreamSupport.stream(
            Spliterators.spliteratorUnknownSize(source.iterator(), 0),
            false
        );
    }

    private <T> T ifBlobExistsOrDefault(Supplier<T> valueSource, T defaultValue) {
        return tryBlobOperationOrDefault(valueSource, e -> defaultValue, BlobErrorCode.BLOB_NOT_FOUND);
    }
    private <T> T tryBlobOperationOrDefault(
        Supplier<T> valueSource,
        Function<BlobStorageException, T> defaultSource,
        BlobErrorCode... expectedErrors
    ) {
        try {
            return valueSource.get();
        } catch (BlobStorageException e) {
            if (Arrays.asList(expectedErrors).contains(e.getErrorCode())) {
                return defaultSource.apply(e);
            }
            throw e;
        }
    }
}