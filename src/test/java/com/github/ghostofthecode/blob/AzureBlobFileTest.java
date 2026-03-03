package com.github.ghostofthecode.blob;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.BiFunction;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.MethodOrderer.OrderAnnotation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.testcontainers.azure.AzuriteContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.blob.BlobServiceVersion;
import com.azure.storage.blob.models.BlobErrorCode;
import com.azure.storage.blob.models.BlobStorageException;

@Testcontainers
@TestMethodOrder(OrderAnnotation.class)
public class AzureBlobFileTest {

    static final String FTP_ROOT = "ftp-root";

    static final String FILE_CONTENTS = "test contents";

    @Container
    static AzuriteContainer azurite = new AzuriteContainer(DockerImageName.parse("mcr.microsoft.com/azure-storage/azurite:3.35.0")) {
        public AzuriteContainer withCommand(String command) { // TODO move to upstream
            return super.withCommand(command + " --skipApiVersionCheck");
        };
    };

    AzureBlobFileContainer fileContainer;
    BlobContainerClient blobContainer;

    @BeforeEach
    void setup() {
        blobContainer = new BlobServiceClientBuilder()
            .connectionString(azurite.getConnectionString())
            .serviceVersion(BlobServiceVersion.V2025_11_05)
            .buildClient()
            .getBlobContainerClient("test-container");
        blobContainer.createIfNotExists();

        var fileContainer = new AzureBlobFileContainer(blobContainer, FTP_ROOT);
        fileContainer.init();

        this.fileContainer = fileContainer;
    }

    @Test
    @Order(0)
    void shouldCreateRootBlobFolder() {
        assertTrue(fileContainer.getRootFile().exists());
        assertTrue(fileContainer.getRootFile().isDirectory());
    }

    @Test
    @Order(0)
    void shouldListEmptyRoot() {
        assertTrue(fileContainer.getRootFile().listChildrenFilesAsStream().toList().isEmpty());
    }

    @Test
    void shouldNotAllowToRemoveRootFolder() {
        var e = assertThrows(IllegalStateException.class, () -> fileContainer.getRootFile().delete());
        assertEquals("Cannot operate on root directory", e.getMessage());
    }

    @Test
    void shouldCreateDirectory() {
        var subdir = fileContainer.getRootFile().resolveFile("subdir");

        assertFalse(subdir.exists());
        assertFalse(subdir.isDirectory());
        subdir.makeDirectory();
        assertTrue(subdir.exists());
        assertTrue(subdir.isDirectory());

        var e = assertThrows(BlobStorageException.class, () -> subdir.makeDirectory());
        assertEquals(BlobErrorCode.BLOB_ALREADY_EXISTS, e.getErrorCode());
    }

    @Test
    void shouldCreateFile() throws IOException {
        var file = fileContainer.getRootFile().resolveFile("file.txt");

        assertFalse(file.exists());
        assertFalse(file.isDirectory());
        assertFalse(file.isFile());

        try (var output = file.createOutputStream()) {
            output.write(FILE_CONTENTS.getBytes(StandardCharsets.UTF_8));
        }
        try (var input = file.createInputStream()) {
             assertEquals(FILE_CONTENTS, new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }

        assertTrue(file.exists());
        assertFalse(file.isDirectory());
        assertTrue(file.isFile());
    }

    @Test
    void shouldListDirectoryContents() throws IOException {
        var root = createHierarchy("/directory-listing-test");

        verifyHierarchy(root);
    }

    @Test
    void shouldMoveHierarchy() throws IOException {
        var source = createHierarchy("/source-to-move");
        var target = fileContainer.getRootFile().resolveFile("/target-to-move");

        source.move(target);

        assertFalse(source.exists());
        assertTrue(target.exists());
        verifyHierarchy(target);
    }

    @Test
    void shouldNotMoveToNonExistentParent() throws IOException {
        var source = createHierarchy("/source-to-non-existent-parent");
        var target = fileContainer.getRootFile().resolveFile("/non-existent-parent/target-to-move2");

        var e = assertThrows(IllegalStateException.class, () -> source.move(target));
        assertEquals("Destination file /non-existent-parent/target-to-move2 has non-existing parent directory /non-existent-parent", e.getMessage());
    }

    private void verifyHierarchy(AzureBlobFile root) throws IOException {
        BiFunction<List<AzureBlobFile>, String, AzureBlobFile> findInListing = (files, name) ->
            files.stream().filter(f -> f.getFullName().equals(name)).findFirst().orElseThrow();

        assertTrue(root.isDirectory());

        var rootFiles = root.listChildrenFilesAsStream().toList();
        var file1 = findInListing.apply(rootFiles, root.getFullName() + "/file1");
        assertTrue(file1.isFile());
        assertEquals(FILE_CONTENTS, readContentsFromFile(file1));
        assertTrue(findInListing.apply(rootFiles, root.getFullName() + "/subdir1").isDirectory());

        var subdir1Files = root.resolveFile("subdir1").listChildrenFilesAsStream().toList();
        assertTrue(findInListing.apply(subdir1Files, root.getFullName() + "/subdir1/subdir2").isDirectory());
        
        var subdir2Files = root.resolveFile("subdir1/subdir2").listChildrenFilesAsStream().toList();
        var file2 = findInListing.apply(subdir2Files, root.getFullName() + "/subdir1/subdir2/file2");
        assertTrue(file2.isFile());
        assertEquals(FILE_CONTENTS, readContentsFromFile(file2));
    }

    private AzureBlobFile createHierarchy(String rootName) throws IOException {
        var hierarchyRoot = fileContainer.getRootFile().resolveFile(rootName);
        hierarchyRoot.makeDirectory();

        var file1 = hierarchyRoot.resolveFile("file1");
        var subdir1 = hierarchyRoot.resolveFile("subdir1");
        var subdir2 = subdir1.resolveFile("subdir2");
        var file2 = subdir2.resolveFile("file2");

        subdir1.makeDirectory();
        subdir2.makeDirectory();
        
        copyContentsToFile(FILE_CONTENTS, file1);
        copyContentsToFile(FILE_CONTENTS, file2);

        return hierarchyRoot;
    }

    void copyContentsToFile(String contents, AzureBlobFile target) throws IOException {
        try (var output = target.createOutputStream()) {
            output.write(contents.getBytes(StandardCharsets.UTF_8));
        }
    }
    String readContentsFromFile(AzureBlobFile file) throws IOException {
        try (var input = file.createInputStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

}
