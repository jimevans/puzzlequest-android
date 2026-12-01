package com.questoffscreen.questoffscreen.core

import com.questoffscreen.questoffscreen.api.apis.PlayingApi
import com.questoffscreen.questoffscreen.api.apis.PuzzlesApi
import com.questoffscreen.questoffscreen.api.apis.QuestsApi
import com.questoffscreen.questoffscreen.api.apis.RunningQuestsApi
import com.questoffscreen.questoffscreen.api.apis.SessionsApi
import com.questoffscreen.questoffscreen.api.apis.UsersApi
import com.questoffscreen.questoffscreen.api.models.ActivatePuzzleRequest
import com.questoffscreen.questoffscreen.api.models.AttemptSolutionRequest
import com.questoffscreen.questoffscreen.api.models.CreatePuzzleRequest
import com.questoffscreen.questoffscreen.api.models.CreatePuzzleRequestHintsInner
import com.questoffscreen.questoffscreen.api.models.CreateQuestRequest
import com.questoffscreen.questoffscreen.api.models.CreateQuestRequestEntrantsInner
import com.questoffscreen.questoffscreen.api.models.CreateQuestRequestPuzzlesInner
import com.questoffscreen.questoffscreen.api.models.CreateUserRequest
import com.questoffscreen.questoffscreen.api.models.EntrantKind
import com.questoffscreen.questoffscreen.api.models.PushTarget
import com.questoffscreen.questoffscreen.api.models.SendQuestTextMessageRequest
import java.util.UUID

/**
 * The test server (scripts/start-test-server.sh), named by the variables in
 * .test-server/env, and what tests do on it as its administrator and as new
 * players of their own, so that each test starts with a player who has no
 * quests.
 */
object TestSite {
    init {
        // The generated classes below are used directly: see ApiJson.
        ApiJson.setUp()
    }

    val url: String? = System.getenv("PQ_TEST_SERVER_URL")
    val userName: String get() = System.getenv("PQ_TEST_USER_NAME")
    val password: String get() = System.getenv("PQ_TEST_PASSWORD")
    val displayName: String get() = System.getenv("PQ_TEST_DISPLAY_NAME") ?: userName
    private val adminUserName: String get() = System.getenv("PQ_TEST_ADMIN_USER_NAME")
    private val adminPassword: String get() = System.getenv("PQ_TEST_ADMIN_PASSWORD")

    private val baseUrl get() = "$url/api/v1"
    private val http = QuestOffscreenApi.defaultHttpClient

    /** A name no one has used, for a user, puzzle, or quest. */
    fun unique(prefix: String) = "$prefix-${UUID.randomUUID().toString().take(8)}"

    fun api(tokens: TokenStore = InMemoryTokenStore()) = QuestOffscreenApi(url!!, tokens)

    /** The API, signed in as that user. */
    suspend fun signedIn(
        userName: String,
        password: String,
    ): QuestOffscreenApi {
        val tokens = InMemoryTokenStore()
        val api = api(tokens)
        tokens.save(api.signIn(userName, password).first)
        return api
    }

    /** A player signed in: their user name, the API as them, and their token. */
    data class Player(
        val userName: String,
        val api: QuestOffscreenApi,
        val token: String,
    )

    /** Signs up a new player, and signs in as them. */
    suspend fun newPlayer(): Player {
        val userName = unique("player")
        UsersApi(baseUrl, http).createUser(
            CreateUserRequest(
                userName = userName,
                email = "$userName@example.com",
                password = password,
                displayName = "Player $userName",
            ),
        )
        val tokens = InMemoryTokenStore()
        val api = api(tokens)
        tokens.save(api.signIn(userName, password).first)
        return Player(userName, api, tokens.read()!!)
    }

    /** The administrator's token, for the setup calls below. */
    suspend fun adminToken(): String = api().signIn(adminUserName, adminPassword).first

    /** Makes a quest of one stop for a player to play on their own, without starting it. */
    fun makeQuest(
        player: String,
        adminToken: String,
        stops: Int = 1,
    ): String = makeQuest(listOf(player), adminToken, stops)

    /**
     * Makes a quest, each player playing it on their own (a race, for more
     * than one), without starting it. Its first stop is "A puzzle", the others
     * "Another puzzle"; each is solved by "piano", and has two hints, the
     * second giving the solution away.
     */
    fun makeQuest(
        players: List<String>,
        adminToken: String,
        stops: Int = 1,
    ): String {
        val puzzles = PuzzlesApi(baseUrl, http).apply { accessTokenProvider = { adminToken } }
        val puzzleNames =
            (1..stops).map { stop ->
                unique("puzzle").also { puzzleName ->
                    puzzles.createPuzzle(
                        CreatePuzzleRequest(
                            puzzleName = puzzleName,
                            solutionKeyword = "piano",
                            solutionText = "A piano",
                            displayName = if (stop == 1) "A puzzle" else "Another puzzle",
                            text = "What has *keys*?",
                            hints =
                                listOf(
                                    CreatePuzzleRequestHintsInner("It makes music", timePenaltySeconds = 60),
                                    CreatePuzzleRequestHintsInner(
                                        "A piano",
                                        solutionWarning = true,
                                        timePenaltySeconds = 300,
                                    ),
                                ),
                        ),
                    )
                }
            }
        val questName = unique("quest")
        QuestsApi(baseUrl, http).apply { accessTokenProvider = { adminToken } }.createQuest(
            CreateQuestRequest(
                questName = questName,
                displayName = "Quest $questName",
                entrants = players.map { CreateQuestRequestEntrantsInner(EntrantKind.player, it) },
                puzzles = puzzleNames.map { CreateQuestRequestPuzzlesInner(it) },
            ),
        )
        return questName
    }

    /** A stop's activation code, as the administrator sees it. */
    fun activationCode(
        questName: String,
        puzzleName: String,
        adminToken: String,
    ): String =
        QuestsApi(baseUrl, http)
            .apply { accessTokenProvider = { adminToken } }
            .getQuest(questName)
            .propertyEntries
            .flatMap { it.puzzles }
            .first { it.puzzleName == puzzleName }
            .activationCode!!

    /**
     * Registers a phone for the player's push notifications, as the app will,
     * so the puzzle master can reach them: only players with the app or a
     * phone number to text can be sent a message. The test server sends
     * nothing to it.
     */
    fun registerPhone(player: Player) {
        SessionsApi(baseUrl, http).apply { accessTokenProvider = { player.token } }.setPushTarget(
            PushTarget(PushTarget.Platform.android, unique("phone"), PushTarget.Environment.development),
        )
    }

    /** As the puzzle master, sends the player a message. */
    fun sendMessage(
        questName: String,
        player: String,
        message: String,
        adminToken: String,
    ) {
        RunningQuestsApi(baseUrl, http)
            .apply { accessTokenProvider = { adminToken } }
            .sendPlayerTextMessage(questName, player, SendQuestTextMessageRequest(message = message))
    }

    /**
     * As the puzzle master, sends the player the challenge "What lights the
     * harbour?", whose answer is "lighthouse" and whose confirmation is "Show
     * this to the bartender".
     */
    fun sendChallenge(
        questName: String,
        player: String,
        adminToken: String,
    ) {
        RunningQuestsApi(baseUrl, http)
            .apply { accessTokenProvider = { adminToken } }
            .sendPlayerTextMessage(
                questName,
                player,
                SendQuestTextMessageRequest(
                    message = "What lights the harbour?",
                    expectedResponse = "lighthouse",
                    responseConfirmation = "Show this to the bartender",
                ),
            )
    }

    fun pause(
        questName: String,
        adminToken: String,
    ) {
        RunningQuestsApi(baseUrl, http).apply { accessTokenProvider = { adminToken } }.pauseQuest(questName)
    }

    fun start(
        questName: String,
        adminToken: String,
    ) {
        RunningQuestsApi(baseUrl, http).apply { accessTokenProvider = { adminToken } }.startQuest(questName)
    }

    fun reset(
        questName: String,
        adminToken: String,
    ) {
        RunningQuestsApi(baseUrl, http).apply { accessTokenProvider = { adminToken } }.resetQuest(questName)
    }

    /**
     * As the player, finds the quest's current stop (with the code the
     * administrator sees) and solves it.
     */
    suspend fun solveCurrentStop(
        questName: String,
        player: Player,
        adminToken: String,
    ) {
        val stop =
            checkNotNull(
                player.api
                    .playerQuest(questName)
                    ?.entry
                    ?.currentStop,
            ) { "no current stop" }
        val code = activationCode(questName, stop.puzzleName, adminToken)
        val playing = PlayingApi(baseUrl, http).apply { accessTokenProvider = { player.token } }
        playing.activatePuzzle(questName, stop.puzzleName, ActivatePuzzleRequest(activationCode = code))
        playing.attemptSolution(questName, stop.puzzleName, AttemptSolutionRequest("piano"))
    }
}
