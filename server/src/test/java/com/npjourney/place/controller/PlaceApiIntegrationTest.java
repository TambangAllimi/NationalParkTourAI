package com.npjourney.place.controller;

import static org.assertj.core.api.Assertions.*;
import com.npjourney.NationalParkTourAiApplication;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Starts the actual server on a new, disposable database. Does not connect to the user's working DB. */
@EnabledIfEnvironmentVariable(named="NPJ_RUN_PLACE_DB_TESTS",matches="true")
class PlaceApiIntegrationTest {
    private final ObjectMapper mapper=new ObjectMapper();
    private final HttpClient http=HttpClient.newHttpClient();
    private String base;

    @Test void migratedReferenceDataCanBeReadThroughAuthenticatedHttp() throws Exception {
        String input=System.getenv("NPJ_PLACE_TEST_JDBC_URL");
        if(input==null || !input.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/place_test"))
            throw new IllegalStateException("Use the isolated place_test container URL");
        String prefix=input.substring(0,input.lastIndexOf('/')+1);
        String user=System.getenv("NPJ_PLACE_TEST_USER"),password=System.getenv("NPJ_PLACE_TEST_PASSWORD");
        String database="npj_place_http_"+UUID.randomUUID().toString().replace("-","");
        boolean created=false;
        ConfigurableApplicationContext context=null;
        try(Connection admin=DriverManager.getConnection(prefix+"postgres",user,password)) {
            try {
                try(Statement sql=admin.createStatement()){sql.execute("CREATE DATABASE "+database);}
                created=true;
                SpringApplication app=new SpringApplication(NationalParkTourAiApplication.class);
                app.setAdditionalProfiles("fake");
                Map<String,Object> props=new HashMap<>();
                props.put("spring.datasource.url",prefix+database);
                props.put("spring.datasource.username",user); props.put("spring.datasource.password",password);
                props.put("app.jwt.secret",UUID.randomUUID().toString()+UUID.randomUUID());
                props.put("server.port",0);
                props.put("app.weather.enabled",false); props.put("app.naver.enabled",false); props.put("app.tourapi.enabled",false);
                app.addInitializers(ctx->ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("place-test",props)));
                context=app.run();
                base="http://127.0.0.1:"+((WebServerApplicationContext)context).getWebServer().getPort();
                JsonNode guest=json(call("POST","/api/v1/users/guest",null),201).path("data");
                String token=guest.path("accessToken").asText(),userId=guest.path("userId").asText();
                var page=json(call("GET","/api/v1/places/map?region=JEONGEUP&size=2",token),200).path("data");
                assertThat(page.path("items").size()).isEqualTo(2);
                assertThat(page.path("totalElements").asLong()).isGreaterThan(2);
                assertThat(page.path("hasNext").asBoolean()).isTrue();
                JsonNode poi=page.path("items").get(0);
                String detail="/api/v1/places/LOCAL_POI/"+poi.path("poiId").asLong();
                assertThat(json(call("GET",detail,null),200).path("data").path("name").asText()).isEqualTo(poi.path("name").asText());
                assertThat(json(call("GET","/api/v1/places/PARK_COURSE/1",null),200).path("data").path("mapAvailable").asBoolean()).isFalse();
                assertThat(json(call("GET",detail+"/enrichment",token),200).path("data").path("naver").path("status").asText()).isEqualTo("NOT_CONFIGURED");
                assertThat(json(call("GET","/api/v1/places/search?query=test",token),200).path("data").path("status").asText()).isEqualTo("NOT_CONFIGURED");
                assertThat(call("GET","/api/v1/places/map?region=JEONGEUP",null).statusCode()).isEqualTo(401);
                assertThat(call("GET","/api/v1/places/map",token).statusCode()).isEqualTo(400);
                assertThat(call("GET","/api/v1/places/LOCAL_POI/999999999",null).statusCode()).isEqualTo(404);
                UUID journeyId=UUID.randomUUID();
                try(Connection db=DriverManager.getConnection(prefix+database,user,password);
                    PreparedStatement sql=db.prepareStatement("INSERT INTO journey(journey_id,user_id,region,origin_lat,origin_lng) VALUES (?,?,'내장산',?,?)")) {
                    sql.setObject(1,journeyId);sql.setString(2,userId);sql.setDouble(3,poi.path("lat").asDouble());sql.setDouble(4,poi.path("lng").asDouble());sql.executeUpdate();
                }
                String path="/api/v1/places/local?journeyId="+journeyId;
                assertThat(json(call("GET",path,token),200).path("data").isArray()).isTrue();
                String stranger=json(call("POST","/api/v1/users/guest",null),201).path("data").path("accessToken").asText();
                assertThat(call("GET",path,stranger).statusCode()).isEqualTo(403);
            } finally {
                if(context!=null)context.close();
                if(created && database.matches("npj_place_http_[a-f0-9]{32}")) {
                    try(Statement sql=admin.createStatement()){sql.execute("DROP DATABASE "+database+" WITH (FORCE)");}
                }
            }
        }
    }
    private HttpResponse<String> call(String method,String path,String token) throws Exception {
        var builder=HttpRequest.newBuilder(URI.create(base+path)).timeout(Duration.ofSeconds(20));
        if(token!=null)builder.header("Authorization","Bearer "+token);
        return http.send(builder.method(method,HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
    private JsonNode json(HttpResponse<String> response,int expected) {
        // Do not expose guest access tokens in assertion failures.
        assertThat(response.statusCode()).isEqualTo(expected);
        return mapper.readTree(response.body());
    }
}
