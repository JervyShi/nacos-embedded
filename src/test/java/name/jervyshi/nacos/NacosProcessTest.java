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

import java.io.File;
import java.nio.file.Paths;

import org.junit.Test;

/**
 * Tests stopping the server process.
 */
public class NacosProcessTest {

    @Test(timeout = 20000)
    public void closeWaitsForProcessExit() throws Exception {
        String classPath = new File(NacosProcessTest.class.getProtectionDomain().getCodeSource()
            .getLocation().toURI()).getAbsolutePath();
        Process process = new ProcessBuilder(Paths.get(System.getProperty("java.home"), "bin",
            "java").toString(), "-cp", classPath, SlowServer.class.getName()).start();
        // wait until the shutdown hook is registered
        assertEquals('r', process.getInputStream().read());

        // nothing listens on the server port, like nacos which closes it before the process exits
        new NacosProcess("127.0.0.1", NacosPortsBuilder.nacosPorts().build(), process).close();

        assertFalse(process.isAlive());
    }

    /** Needs some time to exit. */
    public static class SlowServer {
        public static void main(String[] args) throws Exception {
            Runtime.getRuntime().addShutdownHook(new Thread() {
                @Override
                public void run() {
                    try {
                        Thread.sleep(1500);
                    } catch (InterruptedException e) {
                        // exit
                    }
                }
            });
            System.out.print("r");
            System.out.flush();
            Thread.sleep(60000);
        }
    }
}
