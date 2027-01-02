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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.Callable;

import org.junit.Assume;
import org.junit.Test;

import com.alibaba.nacos.api.NacosFactory;
import com.alibaba.nacos.api.config.ConfigService;
import com.alibaba.nacos.api.naming.NamingService;

import name.jervyshi.nacos.exception.NacosEmbeddedException;
import name.jervyshi.nacos.infra.NacosClient;

/**
 * Tests nacos 3.x with a real nacos client. Requires jdk 17+, which is taken from the environment variable
 * JAVA_HOME_17 or JAVA_HOME_17_* (set by GitHub Actions) when the tests are running on an older one.
 */
public class NacosV3StarterTest {

    /** no actuator endpoint, no plugins directory */
    @Test
    public void startV30() throws Exception {
        startAndUse("3.0.0");
    }

    /** crashes without the module options, the plugins are separated from the server jar */
    @Test
    public void startV32() throws Exception {
        startAndUse("3.2.4");
    }

    /** auth is enabled by default */
    @Test
    public void startV33() throws Exception {
        startAndUse("3.3.1");
    }

    /** a new server can be started on the same port right after the old one is closed */
    @Test
    public void restartOnSamePort() throws Exception {
        NacosPorts ports = NacosPortsBuilder.nacosPorts().build();
        for (int i = 0; i < 2; i++) {
            try (NacosProcess process = builder("3.3.1").withServerPort(ports.getServerPort())
                .withConsolePort(ports.getConsolePort()).build().start()) {
                assertEquals(ports.getServerPort(), process.getServerPort());
                assertEquals(ports.getConsolePort(), process.getConsolePort());
            }
        }
    }

    @Test
    public void explainOldJava() {
        Path oldJava = Paths.get(System.getProperty("java.home"));
        Assume.assumeTrue("requires jdk 8 - 16", isOldJava());

        try {
            NacosStarterBuilder.nacosStarter().withNacosVersion("3.3.1").withJavaHome(oldJava)
                .build().start();
        } catch (NacosEmbeddedException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("nacos 3.x requires jdk 17+"));
            assertTrue(e.getMessage(), e.getMessage().contains(oldJava.toString()));
            return;
        }
        fail("start should fail");
    }

    private static void startAndUse(String version) throws Exception {
        NacosProcess process = builder(version).build().start();
        try {
            assertNotEquals(process.getServerPort(), process.getConsolePort());
            assertEquals(200, getStatus(process, "/v3/console/core/namespace/list"));

            Properties properties = new Properties();
            properties.put("serverAddr", process.getHost() + ":" + process.getServerPort());
            useConfig(NacosFactory.createConfigService(properties));
            useNaming(NacosFactory.createNamingService(properties));
        } finally {
            process.close();
        }
        assertFalse(NacosClient.forV3(process.getHost(),
            process.getServerPort(), process.getConsolePort()).isHealthy());
    }

    private static void useConfig(final ConfigService configService) throws Exception {
        try {
            assertTrue(configService.publishConfig("dataId", "group", "content"));
            // the published config is available asynchronously
            waitUntilEquals("content", new Callable<Object>() {
                @Override
                public Object call() throws Exception {
                    return configService.getConfig("dataId", "group", 3000);
                }
            });
        } finally {
            configService.shutDown();
        }
    }

    private static void useNaming(final NamingService namingService) throws Exception {
        try {
            namingService.registerInstance("service", "127.0.0.1", 12345);
            waitUntilEquals(1, new Callable<Object>() {
                @Override
                public Object call() throws Exception {
                    return namingService.getAllInstances("service", false).size();
                }
            });
        } finally {
            namingService.shutDown();
        }
    }

    private static void waitUntilEquals(Object expected, Callable<Object> actual) throws Exception {
        long deadline = System.currentTimeMillis() + 10000;
        while (!expected.equals(actual.call()) && System.currentTimeMillis() < deadline) {
            Thread.sleep(100);
        }
        assertEquals(expected, actual.call());
    }

    private static int getStatus(NacosProcess process, String path) throws Exception {
        URL url = new URL("http", process.getHost(), process.getConsolePort(), path);
        return ((HttpURLConnection) url.openConnection()).getResponseCode();
    }

    private static NacosStarterBuilder builder(String version) {
        NacosStarterBuilder builder = NacosStarterBuilder.nacosStarter().withNacosVersion(version);
        if (isOldJava()) {
            Path javaHome = findJava17();
            // do not skip silently on ci
            if (System.getenv("CI") != null) {
                assertNotNull("jdk 17 is required", javaHome);
            }
            Assume.assumeNotNull(javaHome);
            builder.withJavaHome(javaHome);
        }
        return builder;
    }

    private static boolean isOldJava() {
        String version = System.getProperty("java.specification.version");
        return version.startsWith("1.") || Integer.parseInt(version) < 17;
    }

    private static Path findJava17() {
        for (Map.Entry<String, String> entry : System.getenv().entrySet()) {
            if (entry.getKey().startsWith("JAVA_HOME_17")
                && Files.isDirectory(Paths.get(entry.getValue()))) {
                return Paths.get(entry.getValue());
            }
        }
        return null;
    }
}
