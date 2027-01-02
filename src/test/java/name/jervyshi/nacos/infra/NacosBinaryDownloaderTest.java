/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package name.jervyshi.nacos.infra;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Tests the download with a stub server.
 */
public class NacosBinaryDownloaderTest {

    private static final int     LENGTH   = 1000;

    @Rule
    public TemporaryFolder       folder   = new TemporaryFolder();

    private final CountDownLatch halfSent = new CountDownLatch(1);

    private final CountDownLatch goOn     = new CountDownLatch(1);

    private ServerSocket         server;

    private Path                 filePath;

    @Before
    public void setup() throws IOException {
        server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        filePath = folder.getRoot().toPath().resolve("nacos.zip");
    }

    @After
    public void cleanup() throws IOException {
        goOn.countDown();
        server.close();
    }

    @Test(timeout = 20000)
    public void archiveIsVisibleOnlyWhenComplete() throws Exception {
        serve(LENGTH);
        final Exception[] failure = new Exception[1];
        Thread downloader = new Thread() {
            @Override
            public void run() {
                try {
                    download();
                } catch (Exception e) {
                    failure[0] = e;
                }
            }
        };
        downloader.start();
        assertTrue(halfSent.await(10, TimeUnit.SECONDS));
        while (folder.getRoot().list().length == 0) {
            Thread.sleep(10);
        }
        assertFalse(Files.exists(filePath));

        goOn.countDown();
        downloader.join();

        assertEquals(null, failure[0]);
        assertArrayEquals(new byte[LENGTH], Files.readAllBytes(filePath));
        assertEquals(1, folder.getRoot().list().length);
    }

    @Test(timeout = 20000)
    public void incompleteDownloadLeavesNothing() throws Exception {
        goOn.countDown();
        serve(LENGTH - 1);
        try {
            download();
            fail("download should fail");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("incomplete download"));
        }
        assertEquals(0, folder.getRoot().list().length);
    }

    private void download() throws IOException {
        NacosBinaryDownloader.download(new URL("http://127.0.0.1:" + server.getLocalPort()), filePath);
    }

    /** Declares the full length but closes the connection after the given number of bytes. */
    private void serve(final int bytes) {
        new Thread() {
            @Override
            public void run() {
                try (Socket socket = server.accept()) {
                    // read the request, unread data would reset the connection
                    byte[] request = new byte[4096];
                    int read = 0;
                    while (!new String(request, 0, read, StandardCharsets.US_ASCII)
                        .contains("\r\n\r\n")) {
                        read += socket.getInputStream().read(request, read, request.length - read);
                    }
                    OutputStream out = socket.getOutputStream();
                    out.write(("HTTP/1.1 200 OK\r\nContent-Length: " + LENGTH + "\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
                    out.write(new byte[LENGTH / 2]);
                    out.flush();
                    halfSent.countDown();
                    goOn.await();
                    out.write(new byte[bytes - LENGTH / 2]);
                    out.flush();
                } catch (Exception e) {
                    // the test fails on the client side
                }
            }
        }.start();
    }
}
