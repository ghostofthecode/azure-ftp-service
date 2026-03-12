package com.github.ghostofthecode;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.FileSystem;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import org.apache.ftpserver.DataConnectionConfigurationFactory;
import org.apache.ftpserver.FtpServer;
import org.apache.ftpserver.FtpServerFactory;
import org.apache.ftpserver.ftplet.FtpException;
import org.apache.ftpserver.listener.ListenerFactory;
import org.apache.ftpserver.usermanager.ClearTextPasswordEncryptor;
import org.apache.ftpserver.usermanager.PropertiesUserManagerFactory;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.blob.BlobServiceVersion;
import com.azure.storage.blob.nio.AzureFileSystem;
import com.azure.storage.blob.nio.AzureFileSystemProvider;
import com.azure.storage.common.StorageSharedKeyCredential;
import com.github.ghostofthecode.ftp.AzureBlobFtpFileSystemFactory;
import com.github.ghostofthecode.sftp.AzureSftpServer;

import lombok.SneakyThrows;

public class Main {

    public static void main(String[] args) throws FtpException, IOException, URISyntaxException, InterruptedException {
        var sftpServer = new AzureSftpServer(
            "ftp-root",
            Arrays.asList(
                "sshd/ssh_host_ecdsa_key",
                "sshd/ssh_host_ed25519_key",
                "sshd/ssh_host_rsa_key"
            )
        );
        sftpServer.setPort(1234);
        sftpServer.setAzureBlobFileSystem(Main::createAzureBlobFileSystem);

        sftpServer.start().await();

        // createFtpServer(createBlobServiceClient()).start();
    }

    @SneakyThrows
    static FileSystem createAzureBlobFileSystem(String container) {
        Map<String, Object> config = new HashMap<>();
        config.put(
            AzureFileSystem.AZURE_STORAGE_SHARED_KEY_CREDENTIAL,
            new StorageSharedKeyCredential("devstoreaccount1", "Eby8vdM02xNOcqFlqUwJPLlmEtlCDXJ1OUzFT50uSRZ6IFsuFq2UVErCz4I6tq/K1SZFPTOtr/KBHBeksoGMGw==")
        );
        config.put(AzureFileSystem.AZURE_STORAGE_FILE_STORES, container);
        
        return new AzureFileSystemProvider().newFileSystem(new URI("azb://?endpoint=http://azurite:10000/devstoreaccount1"), config);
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
