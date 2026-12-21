package com.autohome.frostmourne.monitor.schedule;

import javax.annotation.Resource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import com.autohome.frostmourne.common.contract.Protocol;
import com.autohome.frostmourne.common.jackson.JacksonUtil;
import com.google.common.collect.ImmutableMap;

@Service
public class RemoteTriggerService implements IRemoteTriggerService {

    private static final Logger LOGGER = LoggerFactory.getLogger(RemoteTriggerService.class);

    // The JDK's default "Java/<version>" User-Agent is rejected by Cloudflare's Browser
    // Integrity Check with HTTP 403 "error code: 1010", which breaks scheduled triggers when
    // the monitor address sits behind a CDN (issue #170). Send a browser-compatible UA.
    private static final String USER_AGENT = "Mozilla/5.0 (compatible; Frostmourne-Monitor)";

    @Resource
    private RestTemplate restTemplate;

    @Value("${frostmourne.monitor.address}")
    private String frostmourneMonitorAddress;

    @Override
    public void trigger(Long alarmId) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(HttpHeaders.USER_AGENT, USER_AGENT);
            HttpEntity<Void> request = new HttpEntity<>(headers);
            Protocol protocol = restTemplate.exchange(
                String.format("%s/alarm/run?_appId=frostmourne-monitor&alarmId={alarmId}", frostmourneMonitorAddress),
                HttpMethod.GET, request, Protocol.class, ImmutableMap.of("alarmId", alarmId)).getBody();
            if (protocol.getReturncode() != 0) {
                LOGGER.error("error when trigger remote, id: {}, response: {}", alarmId, JacksonUtil.serialize(protocol));
            }
        } catch (Exception ex) {
            LOGGER.error("error when trigger remote, id: {}", alarmId, ex);
        }

    }
}
