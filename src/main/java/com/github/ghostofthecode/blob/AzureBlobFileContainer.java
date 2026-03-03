package com.github.ghostofthecode.blob;

import java.util.Objects;

import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.models.BlobErrorCode;
import com.azure.storage.blob.models.BlobStorageException;

public class AzureBlobFileContainer {
    private final AzureBlobFile rootFile;

    public AzureBlobFileContainer(BlobContainerClient containerClient, String rootPrefix) {
        this.rootFile = new AzureBlobFile(
            Objects.requireNonNull(rootPrefix),
            AzureBlobFiileNameUtil.SEPARATOR,
            Objects.requireNonNull(containerClient)
        );
    }

    public void init() {
        try {
            rootFile.makeDirectory();
        } catch (BlobStorageException e) {
            if (e.getErrorCode() != BlobErrorCode.BLOB_ALREADY_EXISTS) {
                throw e;
            }
        }
    }

    public AzureBlobFile getRootFile() {
        return rootFile;
    }

    public AzureBlobFile resolveFile(String name) {
        return rootFile.resolveFile(name);
    }

    // GENERIC TODO
    // configurable timeouts
}
