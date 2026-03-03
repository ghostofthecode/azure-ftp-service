package com.github.ghostofthecode;

import java.io.File;
import java.io.FileNotFoundException;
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
import com.github.ghostofthecode.ftp.AzureBlobFileSystemFactory;

public class Main {

    public static void main(String[] args) throws FtpException, FileNotFoundException {
        createFtpServer(createBlobServiceClient()).start();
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

        ftpServerFactory.setFileSystem(new AzureBlobFileSystemFactory(initContainer(blobServiceClient), "ftproot"));

        return ftpServerFactory.createServer();
    }

    private static BlobContainerClient initContainer(BlobServiceClient blobServiceClient) {
        var containerClient = blobServiceClient.getBlobContainerClient("test-container");
        containerClient.createIfNotExists();
        return containerClient;
    }

}
