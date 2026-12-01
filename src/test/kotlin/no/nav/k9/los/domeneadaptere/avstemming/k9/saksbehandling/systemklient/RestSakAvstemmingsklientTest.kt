package no.nav.k9.los.domeneadaptere.avstemming.k9.saksbehandling.systemklient

import io.kotest.matchers.shouldBe
import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.testApplication
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import no.nav.helse.dusseldorf.oauth2.client.AccessTokenClient
import no.nav.helse.dusseldorf.oauth2.client.AccessTokenResponse
import no.nav.k9.los.infrastruktur.idtoken.IIdToken
import org.junit.jupiter.api.Test

class RestSakAvstemmingsklientTest {
    private val scope = "api://k9-sak/.default"
    private val tokens = mockk<AccessTokenClient> {
        every { getOnBehalfOfAccessToken(setOf(scope), "brukertoken") } returns AccessTokenResponse("obotoken", 3600, "Bearer")
    }
    private val idToken = mockk<IIdToken> {
        every { value } returns "brukertoken"
    }

    @Test
    fun `henter åpne behandlinger med OBO-token for innlogget bruker`() = testApplication {
        externalServices {
            hosts("http://k9-sak") {
                routing {
                    get("/los/avstemming/behandlingstilstand-alle-ikke-avsluttede") {
                        call.request.headers[HttpHeaders.Authorization] shouldBe "Bearer obotoken"
                        call.respondText("[]", ContentType.Application.Json)
                    }
                }
            }
        }
        val klient = RestSakAvstemmingsklient("http://k9-sak", "k9sak", tokens, scope, client)

        withContext(Dispatchers.IO) { klient.hentÅpneBehandlinger(idToken) } shouldBe emptyList()

        verify(exactly = 1) { tokens.getOnBehalfOfAccessToken(setOf(scope), "brukertoken") }
        verify(exactly = 0) { tokens.getClientCredentialsAccessToken(any()) }
    }
}
