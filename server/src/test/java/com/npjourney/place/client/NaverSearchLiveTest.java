package com.npjourney.place.client;

import static org.assertj.core.api.Assertions.*;
import com.npjourney.pipeline.client.ExternalJsonClient;
import com.npjourney.place.dto.NaverSearchResponseDto.Status;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.ObjectMapper;

@EnabledIfEnvironmentVariable(named="NPJ_RUN_LIVE_API_TESTS",matches="true")
class NaverSearchLiveTest {
    @Test void privateCredentialsCanSearchWithoutLoggingThem() throws Exception {
        Properties keys=new Properties();
        try(var reader=Files.newBufferedReader(Path.of(System.getProperty("user.home"),".npjourney","api-keys.properties"),StandardCharsets.UTF_8)) {
            keys.load(reader);
        }
        var client=new NaverLocalSearchClient(new ExternalJsonClient(new ObjectMapper()),
                keys.getProperty("app.naver.client-id",""),keys.getProperty("app.naver.client-secret",""),true);
        var result=client.search("정읍 음식점",3,"random");
        assertThat(result.status()).isEqualTo(Status.AVAILABLE);
        assertThat(result.items()).isNotEmpty().hasSizeLessThanOrEqualTo(3);
        assertThat(result.items()).allSatisfy(item->assertThat(item.name()).isNotBlank().doesNotContain("<b>"));
    }
}
