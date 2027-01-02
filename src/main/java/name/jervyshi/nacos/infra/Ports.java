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

import java.io.IOException;
import java.net.ServerSocket;
import java.util.concurrent.ThreadLocalRandom;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import name.jervyshi.nacos.exception.NacosEmbeddedException;

/**
 * The type Ports.
 * @author JervyShi
 * @version $Id : Ports.java, v 0.1 2019-02-10 22:42 JervyShi Exp $$
 */
public class Ports {

    /** logger */
    private static final Logger logger       = LoggerFactory.getLogger(Ports.class);

    /** below the ephemeral port range of the operating systems, so that outgoing connections do not take them */
    private static final int    MIN_PORT     = 11000;

    private static final int    MAX_PORT     = 31000;

    private static final int    MAX_ATTEMPTS = 100;

    /**
     * Next available int.
     *
     * @return the int
     */
    public static int nextAvailable() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (Exception e) {
            logger.error("get available port error", e);
        }
        return -1;
    }

    /**
     * Next available port whose derived ports are available too. The port is chosen randomly instead of by the
     * operating system, because macOS assigns ports sequentially and may keep returning unusable ones.
     *
     * @param offsets the offsets of the derived ports, between -1001 and 1001
     * @return the port
     */
    public static int nextAvailable(int... offsets) {
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            int port = ThreadLocalRandom.current().nextInt(MIN_PORT, MAX_PORT);
            boolean available = isAvailable(port);
            for (int offset : offsets) {
                available = available && isAvailable(port + offset);
            }
            if (available) {
                return port;
            }
        }
        throw new NacosEmbeddedException("can not find an available port");
    }

    private static boolean isAvailable(int port) {
        try (ServerSocket ignored = new ServerSocket(port)) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
