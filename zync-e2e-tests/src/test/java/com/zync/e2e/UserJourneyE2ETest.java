package com.zync.e2e;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import org.junit.jupiter.api.*;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 7.5 — Full user journey end-to-end test.
 *
 *   register A → register B → login A → browse movies → request stream token
 *   → create watch party (invites B) → DM A→B with chat message
 *   → wait for B's notification (party invite Kafka event consumed)
 *
 * Runs against the live local stack. Hits services directly (not via gateway)
 * because the gateway's chunked-transfer responses break REST Assured's parser.
 * The trust boundary normally enforced by the gateway is simulated by sending
 * both a real Authorization header (validated by JwtAuthFilter) and an X-User-ID
 * header (read by gateway-injected-pattern controllers).
 *
 * Prerequisites:
 *   - All 9 services UP, 7 containers UP (see start-dev.sh).
 *   - infra/supabase/e2e-fixtures.sql executed in Supabase SQL Editor.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class UserJourneyE2ETest {

    private static final String AUTH          = "http://localhost:8081";
    private static final String MOVIE         = "http://localhost:8083";
    private static final String STREAMING     = "http://localhost:8084";
    private static final String WATCHPARTY    = "http://localhost:8085";
    private static final String CHAT          = "http://localhost:8086";
    private static final String NOTIFICATIONS = "http://localhost:8087";
    private static final String MOVIE_ID      = "mov_e2e_test_movie";

    private static String suffix;
    private static String jwtA;
    private static String userIdA;
    private static String userIdB;
    private static String convId;

    @BeforeAll
    void setUp() {
        suffix = UUID.randomUUID().toString().substring(0, 8);
        RestAssured.config = RestAssured.config()
            .httpClient(RestAssured.config().getHttpClientConfig()
                .setParam("http.connection.timeout", 5_000)
                .setParam("http.socket.timeout", 15_000));
    }

    // ─── 1. Register user A ──────────────────────────────────────────────
    @Test
    @Order(1)
    void registerUserA() {
        Response r = given()
            .contentType(ContentType.JSON)
            .header("X-Device-ID", "e2e-A-" + suffix)
            .body(String.format("""
                {
                  "username": "e2e_a_%s",
                  "email":    "e2e_a_%s@zync.test",
                  "password": "Password123!",
                  "displayName": "E2E User A",
                  "deviceName": "junit",
                  "platform": "WEB"
                }""", suffix, suffix))
            .when()
            .post(AUTH + "/auth/register")
            .then()
            .statusCode(201)
            .body("success", is(true))
            .body("data.accessToken", notNullValue())
            .body("data.user.id", startsWith("usr_"))
            .extract().response();

        jwtA = r.path("data.accessToken");
        userIdA = r.path("data.user.id");
        assertNotNull(jwtA, "JWT for user A must be issued");
        assertNotNull(userIdA, "userId for user A must be returned");
    }

    // ─── 2. Register user B (recipient of party invite + DM) ─────────────
    @Test
    @Order(2)
    void registerUserB() {
        Response r = given()
            .contentType(ContentType.JSON)
            .header("X-Device-ID", "e2e-B-" + suffix)
            .body(String.format("""
                {
                  "username": "e2e_b_%s",
                  "email":    "e2e_b_%s@zync.test",
                  "password": "Password123!",
                  "displayName": "E2E User B",
                  "deviceName": "junit",
                  "platform": "WEB"
                }""", suffix, suffix))
            .when()
            .post(AUTH + "/auth/register")
            .then()
            .statusCode(201)
            .body("data.user.id", startsWith("usr_"))
            .extract().response();

        userIdB = r.path("data.user.id");
        assertNotEquals(userIdA, userIdB, "User B must be distinct from User A");
    }

    // ─── 3. Login as A — re-issues fresh tokens, verifies the round-trip ─
    @Test
    @Order(3)
    void loginUserA() {
        Response r = given()
            .contentType(ContentType.JSON)
            .header("X-Device-ID", "e2e-A-" + suffix)
            .body(String.format("""
                {
                  "email":    "e2e_a_%s@zync.test",
                  "password": "Password123!",
                  "deviceName": "junit",
                  "platform": "WEB"
                }""", suffix))
            .when()
            .post(AUTH + "/auth/login")
            .then()
            .statusCode(200)
            .body("data.accessToken", notNullValue())
            .body("data.user.id", equalTo(userIdA))
            .extract().response();

        jwtA = r.path("data.accessToken");
    }

    // ─── 4. Browse the catalog — GraphQL query for movies ────────────────
    @Test
    @Order(4)
    void browseMoviesGraphQL() {
        String query = """
            { "query": "{ movies(page:0, size:10) { totalElements content { id title status } } }" }
            """;

        Response r = given()
            .contentType(ContentType.JSON)
            .header("Authorization", "Bearer " + jwtA)
            .body(query)
            .when()
            .post(MOVIE + "/graphql")
            .then()
            .statusCode(200)
            .extract().response();

        List<String> ids = r.path("data.movies.content.id");
        assertNotNull(ids, "GraphQL movies query must return a content list");
        assertTrue(ids.contains(MOVIE_ID),
            "Seeded movie '" + MOVIE_ID + "' must be present — did you run infra/supabase/e2e-fixtures.sql?");
    }

    // ─── 5. Request a stream token for the seeded movie ──────────────────
    @Test
    @Order(5)
    void issueStreamToken() {
        given()
            .contentType(ContentType.JSON)
            .header("Authorization", "Bearer " + jwtA)
            .header("X-User-ID", userIdA)
            .header("X-User-Tier", "FREE")
            .when()
            .post(STREAMING + "/stream/" + MOVIE_ID + "/token")
            .then()
            .statusCode(200)
            .body("data.streamToken", startsWith("stk_"))
            .body("data.movieId", equalTo(MOVIE_ID))
            .body("data.expiresIn", greaterThan(0));
    }

    // ─── 6. Create a watch party + invite user B ─────────────────────────
    @Test
    @Order(6)
    void createWatchPartyInvitingB() {
        given()
            .contentType(ContentType.JSON)
            .header("Authorization", "Bearer " + jwtA)
            .header("X-User-ID", userIdA)
            .body(String.format("""
                {
                  "movieId": "%s",
                  "maxMembers": 5,
                  "invitedUserIds": ["%s"]
                }""", MOVIE_ID, userIdB))
            .when()
            .post(WATCHPARTY + "/party")
            .then()
            .statusCode(201)
            .body("data.partyId", notNullValue())
            .body("data.movieId", equalTo(MOVIE_ID));
    }

    // ─── 7. Create DM (A↔B) and send a message ───────────────────────────
    @Test
    @Order(7)
    void chatBetweenAandB() {
        Response convRes = given()
            .contentType(ContentType.JSON)
            .header("Authorization", "Bearer " + jwtA)
            .body(String.format("""
                {
                  "type": "ONE_TO_ONE",
                  "memberIds": ["%s"]
                }""", userIdB))
            .when()
            .post(CHAT + "/conversations")
            .then()
            .statusCode(201)
            .body("data.id", notNullValue())
            .extract().response();

        convId = convRes.path("data.id");

        given()
            .contentType(ContentType.JSON)
            .header("Authorization", "Bearer " + jwtA)
            .body("""
                {
                  "type": "TEXT",
                  "content": "Hello from E2E suite — party invite incoming"
                }""")
            .when()
            .post(CHAT + "/conversations/" + convId + "/messages")
            .then()
            .statusCode(anyOf(is(200), is(201)))
            .body("data.id", notNullValue());
    }

    // ─── 8. Notification ── poll B's notification inbox until the
    //        party invite Kafka event has been consumed and persisted ────
    //
    //  The gateway has a routing collision where chat-service shadows
    //  /notifications/**, so we go straight to notification-service.
    //  That service trusts X-User-ID (jwt-validation feature flag is off
    //  for this service per its application.properties).
    //
    @Test
    @Order(8)
    void userBReceivesPartyInviteNotification() {
        // Tightened from "list non-empty" to "PARTY_INVITE present". Other steps
        // (chat message in step 7) can also produce notifications via NEW_MESSAGE,
        // so a loose check would pass even if the party.events → notification path
        // is broken.
        await()
            .atMost(Duration.ofSeconds(30))
            .pollInterval(Duration.ofSeconds(1))
            .untilAsserted(() -> {
                List<String> types = given()
                    .header("X-User-ID", userIdB)
                    .when()
                    .get(NOTIFICATIONS + "/notifications")
                    .then()
                    .statusCode(200)
                    .extract().path("data.type");

                assertNotNull(types, "notification list payload must be present");
                assertTrue(types.contains("PARTY_INVITE"),
                    "User B must receive a PARTY_INVITE notification from the watch party — got types: " + types);
            });
    }
}
