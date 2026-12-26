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
package name.jervyshi.nacos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.apache.commons.io.IOUtils;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import name.jervyshi.nacos.exception.NacosEmbeddedException;

/**
 * Tests start failures with a stub nacos-server.jar, no network required.
 */
public class NacosStarterFailureTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test(timeout = 20000)
    public void failFastWhenServerExits() throws Exception {
        NacosStarter starter = starterOf(ExitingServer.class, 15);

        long startTime = System.currentTimeMillis();
        NacosEmbeddedException e = startAndExpectFailure(starter);

        assertTrue(System.currentTimeMillis() - startTime < 10000);
        assertTrue(e.getMessage(), e.getMessage().contains("exited unexpectedly with code 3"));
        assertTrue(e.getMessage(), e.getMessage().contains("message on stdout"));
        assertTrue(e.getMessage(), e.getMessage().contains("message on stderr"));
    }

    @Test(timeout = 20000)
    public void destroyServerWhenStartTimeout() throws Exception {
        NacosPorts ports = NacosPortsBuilder.nacosPorts().build();
        NacosStarter starter = starterOf(UnhealthyServer.class, ports, 3);

        NacosEmbeddedException e = startAndExpectFailure(starter);

        assertTrue(e.getMessage(), e.getMessage().contains("in 3 seconds"));
        // proves the server was really running, and output bigger than the pipe buffer did not block it
        assertTrue(e.getMessage(), e.getMessage().contains("listening"));
        try (Socket ignored = new Socket("127.0.0.1", ports.getServerPort())) {
            fail("server process should be destroyed");
        } catch (ConnectException expected) {
            // server stopped
        }
    }

    @Test(timeout = 20000)
    public void keepRootCauseWhenArchiveIsUnavailable() throws Exception {
        Path downloadPath = folder.getRoot().toPath();
        // a directory in place of the archive makes unzip fail without network
        Files.createDirectory(downloadPath.resolve("nacos-server-test.zip"));
        NacosStarter starter = new NacosStarter("test", downloadPath, "127.0.0.1",
            NacosPortsBuilder.nacosPorts().build(), "key", null);

        NacosEmbeddedException e = startAndExpectFailure(starter);

        assertEquals("unzip files error", e.getCause().getMessage());
        assertTrue(e.getCause().getCause() instanceof IOException);
    }

    private static NacosEmbeddedException startAndExpectFailure(NacosStarter starter) {
        try {
            starter.start();
        } catch (NacosEmbeddedException e) {
            return e;
        }
        throw new AssertionError("start should fail");
    }

    private NacosStarter starterOf(Class<?> server, int timeoutSeconds) throws IOException {
        return starterOf(server, NacosPortsBuilder.nacosPorts().build(), timeoutSeconds);
    }

    private NacosStarter starterOf(Class<?> server, NacosPorts ports, int timeoutSeconds)
                                                                                         throws IOException {
        Path downloadPath = folder.getRoot().toPath();
        Path target = downloadPath.resolve(ports.getServerPort() + File.separator + "nacos"
                                           + File.separator + "target");
        Files.createDirectories(target);

        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, server.getName());
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(target
            .resolve("nacos-server.jar")), manifest)) {
            // jdk8 resolves the enclosing class and all its nested classes when launching a nested class
            for (Class<?> clazz : new Class<?>[] { NacosStarterFailureTest.class, ExitingServer.class,
                    UnhealthyServer.class }) {
                String classFile = clazz.getName().replace('.', '/') + ".class";
                try (InputStream in = clazz.getClassLoader().getResourceAsStream(classFile)) {
                    jar.putNextEntry(new JarEntry(classFile));
                    IOUtils.copy(in, jar);
                    jar.closeEntry();
                }
            }
        }
        return new NacosStarter("test", downloadPath, "127.0.0.1", ports, "key", null, timeoutSeconds);
    }

    /** Prints messages and exits. */
    public static class ExitingServer {
        public static void main(String[] args) {
            System.out.println("message on stdout");
            System.err.println("message on stderr");
            System.exit(3);
        }
    }

    /** Listens on the server port but never answers. */
    public static class UnhealthyServer {
        public static void main(String[] args) throws Exception {
            java.net.ServerSocket socket = new java.net.ServerSocket(Integer.getInteger("server.port"));
            for (int i = 0; i < 5000; i++) {
                System.out.println("some output to fill up the pipe buffer " + i);
            }
            System.out.println("listening");
            Thread.sleep(60000);
            socket.close();
        }
    }
}
