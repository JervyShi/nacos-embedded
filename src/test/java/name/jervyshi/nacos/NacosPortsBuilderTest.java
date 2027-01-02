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
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.net.ServerSocket;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import name.jervyshi.nacos.exception.NacosEmbeddedException;

/**
 * Tests the ports selection.
 */
public class NacosPortsBuilderTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void randomPortsDoNotConflict() throws Exception {
        for (int i = 0; i < 200; i++) {
            NacosPorts ports = NacosPortsBuilder.nacosPorts().build();
            int server = ports.getServerPort();
            // stay below the ephemeral ports, the derived grpc ports are always valid then
            assertTrue("server port " + server, server + 1001 < 32768);
            // all the ports can be used at the same time
            try (ServerSocket s1 = new ServerSocket(server);
                    ServerSocket s2 = new ServerSocket(server - 1000);
                    ServerSocket s3 = new ServerSocket(server + 1000);
                    ServerSocket s4 = new ServerSocket(server + 1001);
                    ServerSocket s5 = new ServerSocket(ports.getConsolePort())) {
                assertNotEquals(server, ports.getConsolePort());
            }
        }
    }

    @Test
    public void keepSpecifiedPorts() {
        NacosPorts ports = NacosPortsBuilder.nacosPorts().withServerPort(8848)
            .withConsolePort(8080).build();
        assertEquals(8848, ports.getServerPort());
        assertEquals(8080, ports.getConsolePort());
    }

    @Test
    public void randomServerPortAvoidsConsolePort() {
        // conflicts with 4 of the 20000 candidates without the check
        for (int i = 0; i < 20000; i++) {
            assertFalse(NacosPortsBuilder.nacosPorts().withConsolePort(18080).build()
                .isConsolePortConflicted());
        }
    }

    @Test
    public void rejectConflictedPortsForV3() {
        for (int consolePort : new int[] { 7848, 8848, 9848, 9849 }) {
            try {
                builder("3.3.1", consolePort).build();
                fail("console port " + consolePort + " should be rejected");
            } catch (NacosEmbeddedException e) {
                assertTrue(e.getMessage(), e.getMessage().contains("conflicts with server port 8848"));
            }
            // the console port is not used before 3.x
            builder("2.2.1", consolePort).build();
        }
    }

    private NacosStarterBuilder builder(String version, int consolePort) {
        return NacosStarterBuilder.nacosStarter().withNacosVersion(version)
            .withDownloadPath(folder.getRoot().toPath()).withServerPort(8848)
            .withConsolePort(consolePort);
    }
}
