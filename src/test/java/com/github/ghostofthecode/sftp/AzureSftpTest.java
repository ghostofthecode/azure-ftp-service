package com.github.ghostofthecode.sftp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.StreamSupport;

import org.apache.sshd.client.SshClient;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClient.DirEntry;
import org.apache.sshd.sftp.common.SftpException;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer.OrderAnnotation;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.testcontainers.azure.AzuriteContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.blob.nio.AzureFileSystem;
import com.azure.storage.blob.nio.AzureFileSystemProvider;
import com.azure.storage.common.StorageSharedKeyCredential;

import lombok.SneakyThrows;

@Testcontainers
@TestMethodOrder(OrderAnnotation.class)
public class AzureSftpTest {

    final static String TEST_BLOB_CONTAINER = "test-container";
    final static int SFTP_PORT = 45632;
    final static String SFTP_BLOB_ROOT_PREFIX = "root";
    final static String FILE_CONTENTS = "test contents";

    final static String HIERARCHY_FILE1_NAME = "file1";
    final static String HIERARCHY_FILE1_PATH = "/" + HIERARCHY_FILE1_NAME;

    @Container
    static AzuriteContainer azurite = new AzuriteContainer(DockerImageName.parse("mcr.microsoft.com/azure-storage/azurite:3.35.0")){
        public AzuriteContainer withCommand(String command) {
            return super.withCommand(command + " --skipApiVersionCheck");
        };
    };

    static AzureSftpServer sftpServer = new AzureSftpServer(
        SFTP_BLOB_ROOT_PREFIX,
        List.of(
            "sshd/ssh_host_ecdsa_key",
            "sshd/ssh_host_ed25519_key",
            "sshd/ssh_host_rsa_key"
        )
    );

    static SshClient sshClient = SshClient.setUpDefaultClient();
    static SftpClient sftpClient;

    @BeforeAll
    static void startServices() throws Exception {
        new BlobServiceClientBuilder()
            .connectionString(azurite.getConnectionString())
            .buildClient().getBlobContainerClient(TEST_BLOB_CONTAINER).createIfNotExists();
        
        sftpServer.setPort(SFTP_PORT);
        sftpServer.setAzureBlobFileSystem(AzureSftpTest::createAzureBlobFileSystem);
        sftpServer.start();

        sftpClient = createSftpClient();
    }
    @AfterAll
    static void cleanup() {
        sshClient.stop();
        sftpServer.stop();
    }

    static SftpClient createSftpClient() throws IOException {
        sshClient.start();

        var clientSession = sshClient
            .connect(TEST_BLOB_CONTAINER, InetSocketAddress.createUnresolved("localhost", SFTP_PORT)).verify().getClientSession();
        clientSession.addPasswordIdentity("does-not-matter");
        clientSession.auth().verify();
        return SftpClientFactory.instance().createSftpClient(clientSession);
    }

    @Test
    @Order(0)
    void shouldCreateRootBlobFolder() throws IOException {
        var azureFileSystem = createAzureBlobFileSystem(TEST_BLOB_CONTAINER);

        assertTrue(Files.isDirectory(azureFileSystem.getPath(SFTP_BLOB_ROOT_PREFIX)));
    }

    @Test
    @Order(0)
    void shouldListEmptyRoot() throws IOException {
        var entries = StreamSupport.stream(sftpClient.readDir("/").spliterator(), false).map(DirEntry::getFilename).toList();

        assertEquals(Arrays.asList("."), entries);
    }

    @Test
    void shouldNotAllowToComeOverRoot() throws IOException {
        assertThrows(SftpException.class, () -> sftpClient.stat("/try-to-escape"));

        sftpClient.mkdir("/../../../try-to-escape");

        assertTrue(sftpClient.stat("/try-to-escape").isDirectory()); 
    }

    @Test
    void shouldNotAllowToRemoveRootFolder() throws IOException {
        assertThrows(SftpException.class, () -> sftpClient.remove("/"));
        assertTrue(sftpClient.stat("/").isDirectory());
    }

    @Test
    void shouldCreateHierarchy() throws IOException {
        var root = createHierarchy("test-hierarchy");

        verifyHierarchy(root);
    }

    @Test
    void shouldRemoveHierarchy() throws IOException {
        var root = createHierarchy("test-hierarchy-for-removal");

        assertTrue(sftpClient.stat(root + HIERARCHY_FILE1_PATH).isRegularFile());
        sftpClient.remove(root + HIERARCHY_FILE1_PATH);
        assertThrows(SftpException.class, () -> sftpClient.stat(root + HIERARCHY_FILE1_PATH));
    }

    private String createHierarchy(String rootName) throws IOException {
        sftpClient.mkdir(rootName);

        var file1 = rootName + HIERARCHY_FILE1_PATH;
        var subdir1 = rootName + "/subdir1";
        var subdir2 = subdir1 + "/subdir2";
        var file2 = subdir2 + "/file2";

        sftpClient.mkdir(subdir1);
        sftpClient.mkdir(subdir2);
        
        copyContentsToFile(FILE_CONTENTS, file1);
        copyContentsToFile(FILE_CONTENTS, file2);

        return sftpClient.canonicalPath(rootName);
    }

    private void verifyHierarchy(String root) throws IOException {
        BiFunction<Iterable<DirEntry>, String, DirEntry> findInListing = (files, name) ->
            StreamSupport.stream(files.spliterator(), false)
                .filter(f -> f.getFilename().equals(name)).findFirst().orElseThrow();

        var file1Path = root + HIERARCHY_FILE1_PATH;
        var subdir1Name = "subdir1";
        var subdir1Path = root + "/" + subdir1Name;
        var subdir2Name = "subdir2";
        var subdir2Path = root + "/subdir1/subdir2";
        var file2Name = "file2";
        var file2Path = subdir2Path + "/" + file2Name;

        assertTrue(sftpClient.stat(root).isDirectory());

        var rootFiles = sftpClient.readDir(root);
        var file1 = findInListing.apply(rootFiles, HIERARCHY_FILE1_NAME);
        assertTrue(file1.getAttributes().isRegularFile());
        assertEquals(FILE_CONTENTS, readContentsFromFile(file1Path));
        assertTrue(findInListing.apply(rootFiles, subdir1Name).getAttributes().isDirectory());

        var subdir1Files = sftpClient.readDir(subdir1Path);
        assertTrue(findInListing.apply(subdir1Files, subdir2Name).getAttributes().isDirectory());
        
        var subdir2Files = sftpClient.readDir(subdir2Path);
        var file2 = findInListing.apply(subdir2Files, file2Name);
        assertTrue(file2.getAttributes().isRegularFile());
        assertEquals(FILE_CONTENTS, readContentsFromFile(file2Path));
    }

    void copyContentsToFile(String contents, String path) throws IOException {
        try (var out = sftpClient.write(path)) {
            out.write(contents.getBytes());
        }
    }
    String readContentsFromFile(String path) throws IOException {
        try (var in = sftpClient.read(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @SneakyThrows
    static FileSystem createAzureBlobFileSystem(String container) {
        azurite.getConnectionString();
        Map<String, Object> config = new HashMap<>();
        config.put(
            AzureFileSystem.AZURE_STORAGE_SHARED_KEY_CREDENTIAL,
            new StorageSharedKeyCredential(
                "devstoreaccount1",
                "Eby8vdM02xNOcqFlqUwJPLlmEtlCDXJ1OUzFT50uSRZ6IFsuFq2UVErCz4I6tq/K1SZFPTOtr/KBHBeksoGMGw=="
            )
        );
        config.put(AzureFileSystem.AZURE_STORAGE_FILE_STORES, container);
        
        return new AzureFileSystemProvider()
            .newFileSystem(
                new URI(String.format(
                    "azb://?endpoint=http://%s:%s/devstoreaccount1",
                    azurite.getHost(), azurite.getMappedPort(10000))
                ),
                config
            );
    }

}
