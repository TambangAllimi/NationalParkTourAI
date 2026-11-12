package com.npjourney.place.repository;

import static org.assertj.core.api.Assertions.*;
import com.npjourney.common.enums.*;
import com.npjourney.place.service.PlaceQuery;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Opt-in PostgreSQL integration; creates and drops only its randomly named test schema. */
@EnabledIfEnvironmentVariable(named="NPJ_RUN_PLACE_DB_TESTS",matches="true")
class LocalPoiMapRepositoryDatabaseTest {
    private JdbcTemplate admin;
    private LocalPoiMapRepository repository;
    private String schema;

    @BeforeEach void createFixture() {
        String url=System.getenv("NPJ_PLACE_TEST_JDBC_URL");
        String user=System.getenv("NPJ_PLACE_TEST_USER"), password=System.getenv("NPJ_PLACE_TEST_PASSWORD");
        admin=new JdbcTemplate(new DriverManagerDataSource(url,user,password));
        schema="place_verify_"+UUID.randomUUID().toString().replace("-","");
        admin.execute("CREATE SCHEMA "+schema);
        var jdbc=new JdbcTemplate(new DriverManagerDataSource(url+(url.contains("?")?"&":"?")+"currentSchema="+schema,user,password));
        jdbc.execute("""
            CREATE TABLE local_poi (
              poi_id bigint PRIMARY KEY, name text, region text, category text, address text,
              lat double precision, lng double precision, business_hours text, price_level smallint,
              suitable_for text, tags text, source text, source_url text, image_url text,
              description text, provider text, external_id text)
            """);
        jdbc.execute("""
            INSERT INTO local_poi(poi_id,name,region,category,lat,lng,source,provider,description) VALUES
            (1,'100%_식당','정읍','식음',35.57,126.86,'PLAN_B_공공','SBIZ',NULL),
            (2,'다른 식당','정읍','식음',35.58,126.87,'PLAN_B_공공','SBIZ','설명'),
            (3,'명소','정읍','관광',35.59,126.88,'PLAN_B_공공','TOURAPI',NULL),
            (4,'무주 식당','무주','식음',35.87,127.7,'PLAN_B_공공','SBIZ',NULL),
            (5,'좌표 없음','정읍','식음',NULL,NULL,'PLAN_B_공공','SBIZ',NULL),
            (6,'NaN 좌표','정읍','식음','NaN',126.86,'PLAN_B_공공','SBIZ',NULL),
            (7,'영점 좌표','정읍','식음',0,0,'PLAN_B_공공','SBIZ',NULL),
            (8,'범위 밖 좌표','정읍','식음',91,126.86,'PLAN_B_공공','SBIZ',NULL)
            """);
        repository=new LocalPoiMapRepository(new NamedParameterJdbcTemplate(jdbc));
    }

    @AfterEach void removeOnlyOwnedSchema() {
        if(admin!=null && schema!=null && schema.matches("place_verify_[a-f0-9]{32}")) admin.execute("DROP SCHEMA "+schema+" CASCADE");
    }

    @Test void filtersRegionCategoryBoundsAndInvalidCoordinates() {
        var page=repository.search(new PlaceQuery(RegionName.JEONGEUP,PoiCategory.FOOD,null,
                35.56,126.85,35.575,126.865,0,100),null,null);
        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.items().getFirst().poiId()).isEqualTo(1L);
        assertThat(page.items().getFirst().description()).isNull();
        assertThat(page.items().getFirst().source()).isEqualTo(DataSource.PLAN_B_PUBLIC);
        assertThat(repository.search(query(null,0,100),null,null).totalElements()).isEqualTo(3);
    }

    @Test void mapShowsDescriptionsFirstAndKeepsOtherPlacesInLaterPages() {
        var first = repository.searchForMap(query(null, 0, 1));
        assertThat(first.items().getFirst().poiId()).isEqualTo(2L);
        assertThat(first.items().getFirst().description()).isEqualTo("설명");
        assertThat(first.totalElements()).isEqualTo(3);
        assertThat(first.hasNext()).isTrue();
        assertThat(repository.searchForMap(query(null, 1, 1)).items().getFirst().poiId()).isEqualTo(1L);
        assertThat(repository.searchForMap(query(null, 2, 1)).items().getFirst().poiId()).isEqualTo(3L);
    }

    @Test void stablePagesExposeTotalAndNextPage() {
        var middle=repository.search(query(null,1,1),null,null);
        assertThat(middle.items().getFirst().poiId()).isEqualTo(2L);
        assertThat(middle.totalElements()).isEqualTo(3); assertThat(middle.hasNext()).isTrue();
        assertThat(repository.search(query(null,2,1),null,null).hasNext()).isFalse();
        assertThat(repository.search(query(null,3,1),null,null).items()).isEmpty();
    }

    @Test void literalWildcardsAndSqlSyntaxStaySearchText() {
        assertThat(repository.search(query("%_",0,100),null,null).items()).extracting("poiId").containsExactly(1L);
        assertThat(repository.search(query("' OR 1=1 --",0,100),null,null).items()).isEmpty();
        assertThat(repository.search(query("식당",0,100),null,null).totalElements()).isEqualTo(2);
    }

    @Test void anchorDistanceAndNearestOrderAreComputedWithoutRouteClaims() {
        var page=repository.search(query(null,0,100),35.57,126.86);
        assertThat(page.items().getFirst().poiId()).isEqualTo(1L);
        assertThat(page.items().getFirst().distanceFromAnchorM()).isEqualTo(0);
        assertThat(page.items().get(1).distanceFromAnchorM()).isBetween(1000,2000);
    }

    private PlaceQuery query(String text,int page,int size) {
        return new PlaceQuery(RegionName.JEONGEUP,null,text,null,null,null,null,page,size);
    }
}
