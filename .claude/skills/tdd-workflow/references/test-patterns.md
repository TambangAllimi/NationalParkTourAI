# TDD 테스트 패턴 — 코드 예시

`SKILL.md`의 Step 2·4와 "테스트 유형" 절에서 참조하는 코드 예시입니다. 절차와 규칙은 `SKILL.md`에 있고, 이 파일은 **테스트 코드를 작성할 때 형태를 확인하기 위해** 읽습니다. 예시의 도메인(Market 등)은 설명용이므로 실제 프로젝트의 도메인 이름으로 바꿔 사용하세요.

## Step 2: 테스트 뼈대 예시

각 사용자 여정마다 정상 / 엣지 / 정렬·규칙 케이스를 뼈대로 먼저 만듭니다.

```java
@DisplayName("의미 기반 시장 검색 (Semantic Search)")
class MarketSearchServiceTest {

    @Test
    @DisplayName("쿼리에 가장 부합하는 관련 시장 목록을 반환한다")
    void returnsRelevantMarketsForQuery() {
        // 테스트 구현
    }

    @Test
    @DisplayName("빈 쿼리가 주어지면 예외 없이 빈 목록을 반환한다")
    void handlesEmptyQueryGracefully() {
        // 엣지 케이스 테스트
    }

    @Test
    @DisplayName("유사도 점수(Similarity score)를 기준으로 내림차순 정렬되어야 한다")
    void sortsResultsBySimilarityScore() {
        // 정렬 로직 테스트
    }
}

```

## Step 4: 최소 구현 예시

RED를 GREEN으로 만들기 위한 **최소한의** 구현입니다.

```java
@Service
public class MarketSearchService {
    public List<Market> searchMarkets(String query) {
        if (query == null || query.isBlank()) {
            return Collections.emptyList();
        }
        // 기본 구현 로직
        return new ArrayList<>();
    }
}

```

## 테스트 패턴 (Testing Patterns)

### 1. 단위 테스트 패턴 (Unit Test Pattern - Mockito)

```java
@ExtendWith(MockitoExtension.class)
@DisplayName("MarketService 단위 테스트")
class MarketServiceTest {

    @Mock
    private MarketRepository marketRepository;

    @InjectMocks
    private MarketService marketService;

    @Test
    @DisplayName("새로운 Market 생성 시 Repository의 save가 호출된다")
    void createsMarketSuccessfully() {
        // Arrange
        MarketDto request = new MarketDto("Test Market", "Description");
        Market savedMarket = new Market(1L, "Test Market", "Description");
        given(marketRepository.save(any(Market.class))).willReturn(savedMarket);

        // Act
        Market result = marketService.createMarket(request);

        // Assert
        assertThat(result.getId()).isEqualTo(1L);
        assertThat(result.getName()).isEqualTo("Test Market");
        verify(marketRepository, times(1)).save(any(Market.class));
    }
}

```

### 2. 통합/슬라이스 테스트 패턴 (Integration/Slice Test Pattern)

#### 데이터 계층 슬라이스 테스트 (`@DataJpaTest`)

```java
@DataJpaTest
@DisplayName("MarketRepository 데이터베이스 검증")
class MarketRepositoryTest {
    
    @Autowired
    private MarketRepository marketRepository;

    @Test
    @DisplayName("상태값이 ACTIVE인 Market만 조회된다")
    void findsActiveMarketsOnly() {
        marketRepository.save(new Market("Market 1", MarketStatus.ACTIVE));
        marketRepository.save(new Market("Market 2", MarketStatus.CLOSED));

        List<Market> activeMarkets = marketRepository.findByStatus(MarketStatus.ACTIVE);

        assertThat(activeMarkets).hasSize(1);
        assertThat(activeMarkets.get(0).getName()).isEqualTo("Market 1");
    }
}

```

#### API 계층 테스트 (`@WebMvcTest` 또는 `@SpringBootTest`)

```java
@WebMvcTest(MarketController.class)
@DisplayName("GET /api/markets 엔드포인트")
class MarketControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private MarketService marketService;

    @Test
    @DisplayName("정상적으로 Market 목록을 반환한다 (200 OK)")
    void returnsMarketsSuccessfully() throws Exception {
        given(marketService.getAllMarkets())
            .willReturn(List.of(new MarketResponse(1L, "Test Market")));

        mockMvc.perform(get("/api/markets")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.size()").value(1))
            .andExpect(jsonPath("$[0].name").value("Test Market"));
    }

    @Test
    @DisplayName("유효하지 않은 파라미터 요청 시 400 Bad Request를 반환한다")
    void validatesQueryParameters() throws Exception {
        mockMvc.perform(get("/api/markets").param("limit", "invalid_number"))
            .andExpect(status().isBadRequest());
    }
}

```

### 3. E2E 테스트 패턴 (Playwright for Java)

```java
import com.microsoft.playwright.*;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@DisplayName("시장 탐색 E2E 워크플로")
class MarketE2ETest {
    static Playwright playwright;
    static Browser browser;
    BrowserContext context;
    Page page;

    @BeforeAll
    static void launchBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @BeforeEach
    void createContextAndPage() {
        context = browser.newContext();
        page = context.newPage();
    }

    @Test
    @DisplayName("사용자가 시장을 검색하고 필터링할 수 있다")
    void userCanSearchAndFilterMarkets() {
        // 페이지 이동
        page.navigate("http://localhost:8080/");
        page.locator("a[href='/markets']").click();

        // 페이지 로딩 확인
        assertThat(page.locator("h1")).containsText("Markets");

        // 시장 검색어 입력
        page.locator("input[placeholder='Search markets']").fill("election");
        
        // 검색 결과 로딩 대기
        page.waitForTimeout(600);

        // 검색 결과 렌더링 확인 (5개)
        Locator results = page.locator("[data-testid='market-card']");
        assertThat(results).hasCount(5);

        // 첫 번째 결과에 검색어가 포함되었는지 확인
        assertThat(results.first()).containsText("election", new LocatorAssertions.ContainsTextOptions().setIgnoreCase(true));

        // 'Active' 필터 적용
        page.locator("button:has-text('Active')").click();

        // 필터링된 결과 확인 (3개)
        assertThat(results).hasCount(3);
    }
}

```
