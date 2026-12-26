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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

/**
 * Tests the health check with a stub server.
 */
public class NacosClientTest {

    private static final String READY     = "{\"code\":0,\"message\":\"success\",\"data\":\"ok\"}";

    private static final String NOT_READY = "{\"code\":30000,\"message\":\"naming not in readiness\",\"data\":null}";

    private HttpServer          server;

    @Before
    public void setup() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
    }

    @After
    public void cleanup() {
        server.stop(0);
    }

    @Test
    public void v3RequiresSuccessCodeOfBothServers() {
        assertTrue(isV3Healthy(READY, READY));
        assertFalse(isV3Healthy(NOT_READY, READY));
        assertFalse(isV3Healthy(READY, NOT_READY));
        assertFalse(isV3Healthy(READY, "<html></html>"));
        assertFalse(isV3Healthy(READY, "{}"));
        assertFalse(isV3Healthy(READY, ""));
    }

    @Test
    public void olderVersionsOnlyRequireStatus() {
        respond("/nacos/actuator/health", "{\"status\":\"UP\"}");
        assertTrue(new NacosClient("127.0.0.1", getPort()).isHealthy());
    }

    private boolean isV3Healthy(String serverBody, String consoleBody) {
        respond("/nacos/v3/admin/core/state/readiness", serverBody);
        respond("/v3/console/health/readiness", consoleBody);
        boolean healthy = NacosClient.forV3("127.0.0.1", getPort(), getPort()).isHealthy();
        server.removeContext("/nacos/v3/admin/core/state/readiness");
        server.removeContext("/v3/console/health/readiness");
        return healthy;
    }

    private int getPort() {
        return server.getAddress().getPort();
    }

    private void respond(String path, String body) {
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        server.createContext(path, new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                exchange.sendResponseHeaders(200, bytes.length == 0 ? -1 : bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            }
        });
    }
}
