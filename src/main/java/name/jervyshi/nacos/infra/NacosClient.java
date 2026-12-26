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
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import org.apache.commons.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONException;
import com.alibaba.fastjson.JSONObject;

/**
 * The type Nacos client.
 * @author JervyShi
 * @version $Id : NacosClient.java, v 0.1 2019-02-09 18:49 JervyShi Exp $$
 */
public class NacosClient {

    /** logger */
    private static final Logger logger = LoggerFactory.getLogger(NacosClient.class);

    private boolean             v3;

    private String[]            healthUrls;

    /**
     * Instantiates a new Nacos client.
     *
     * @param host the host 
     * @param port the port
     */
    public NacosClient(String host, int port) {
        this(false, String.format("http://%s:%d/nacos/actuator/health", host, port));
    }

    private NacosClient(boolean v3, String... healthUrls) {
        this.v3 = v3;
        this.healthUrls = healthUrls;
    }

    /**
     * Creates a client for nacos 3.x. The console is a separate web server which starts after the main server,
     * and the actuator endpoint does not exist in 3.0.0, so the readiness of both servers is checked instead.
     *
     * @param host the host
     * @param serverPort the server port
     * @param consolePort the console port
     * @return the nacos client
     */
    public static NacosClient forV3(String host, int serverPort, int consolePort) {
        return new NacosClient(true, String.format("http://%s:%d/nacos/v3/admin/core/state/readiness",
            host, serverPort), String.format("http://%s:%d/v3/console/health/readiness", host,
            consolePort));
    }

    /**
     * Is healthy boolean.
     *
     * @return the boolean
     */
    public boolean isHealthy() {
        for (String healthUrl : healthUrls) {
            if (!isOk(healthUrl)) {
                return false;
            }
        }
        return true;
    }

    private boolean isOk(String healthUrl) {
        try {
            URL url = new URL(healthUrl);
            HttpURLConnection urlConnection = (HttpURLConnection) url.openConnection();
            urlConnection.setConnectTimeout(1000);
            urlConnection.setReadTimeout(1000);
            int status = urlConnection.getResponseCode();
            // the readiness endpoints of 3.x may return 200 with an error code in the body
            return status == 200 && (!v3 || isSuccess(urlConnection));
        } catch (IOException | JSONException e) {
            return false;
        }
    }

    private boolean isSuccess(HttpURLConnection urlConnection) throws IOException {
        try (InputStream inputStream = urlConnection.getInputStream()) {
            JSONObject result = JSON.parseObject(IOUtils.toString(inputStream,
                StandardCharsets.UTF_8));
            return result != null && Integer.valueOf(0).equals(result.getInteger("code"));
        }
    }
}
