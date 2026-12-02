package no.nav.k9.los

import io.ktor.server.config.*
import no.nav.helse.dusseldorf.ktor.auth.clients
import no.nav.helse.dusseldorf.ktor.auth.issuers
import no.nav.helse.dusseldorf.ktor.auth.withoutAdditionalClaimRules
import no.nav.helse.dusseldorf.ktor.core.getOptionalString
import no.nav.helse.dusseldorf.ktor.core.getRequiredString
import no.nav.k9.los.domeneadaptere.eventmottak.kafka.IKafkaConfig
import no.nav.k9.los.domeneadaptere.eventmottak.kafka.KafkaAivenConfig
import no.nav.k9.los.infrastruktur.db.createHikariConfig
import org.apache.kafka.clients.consumer.OffsetResetStrategy
import java.net.URI
import java.time.Duration
import java.time.temporal.ChronoUnit

data class Configuration(private val config: ApplicationConfig) {
    companion object {
        internal const val AZURE_V2_ALIAS = "azure-v2"
    }

    val koinProfile: KoinProfile = run {
        val clustername = config.getOptionalString("nav.clustername", secret = false)
        val vaultMountpath = config.getOptionalString("nav.db.vault_mountpath", secret = false)
        val profil = when {
            clustername == "dev-fss" -> KoinProfile.PREPROD
            clustername == "prod-fss" -> KoinProfile.PROD
            // k9-verdikjede setter NAIS_CLUSTER_NAME=LOCALHOST-FSS
            clustername?.startsWith("LOCALHOST") == true && vaultMountpath.isNullOrBlank() -> KoinProfile.VERDIKJEDE
            clustername.isNullOrBlank() && vaultMountpath.isNullOrBlank() -> KoinProfile.LOCAL
            else -> error("Ugyldig miljøkonfigurasjon: NAIS_CLUSTER_NAME='$clustername'")
        }
        check(profil.kjørerUtenforNais || !vaultMountpath.isNullOrBlank()) {
            "DB_VAULT_MOUNTPATH må være satt for NAIS_CLUSTER_NAME='$clustername'"
        }
        profil
    }

    private val clients = config.clients()

    internal fun issuers() = config.issuers().withoutAdditionalClaimRules()

    internal fun clients() = clients

    internal fun pdlUrl() = URI(config.getRequiredString("nav.register_urls.pdl_url", secret = false))
    internal fun k9Url() = config.getRequiredString("nav.register_urls.k9_url", secret = false)
    internal fun k9KlageUrl() = config.getRequiredString("nav.register_urls.k9_klage_url", secret = false)
    internal fun k9PunsjUrl() = config.getRequiredString("nav.register_urls.k9_punsj_url", secret = false)
    internal fun k9FrontendUrl() = config.getRequiredString("nav.register_urls.k9_frontend_url", secret = false)
    internal fun k9PunsjFrontendUrl() =
        config.getRequiredString("nav.register_urls.k9_punsj_frontend_url", secret = false)
    internal fun aktivitetspengerFrontendUrl() = config.getRequiredString("nav.register_urls.aktivitetspenger_frontend_url", secret = false)

    internal fun ungdomsprogramytelsenFrontendUrl() = config.getRequiredString("nav.register_urls.ungdomsprogramytelsen_frontend_url", secret = false)

    internal fun sifAbacPdpUrl() = config.getRequiredString("nav.register_urls.sif_abac_pdp_url", secret = false)
    internal fun sifAbacPdpScope(): String {
        return "api://${when (koinProfile) {
            KoinProfile.LOCAL, KoinProfile.VERDIKJEDE -> "local"
            KoinProfile.PREPROD -> "dev"
            KoinProfile.PROD -> "prod"
        }}-fss.k9saksbehandling.sif-abac-pdp/.default"
    }

    internal fun hikariConfig() = createHikariConfig(
        jdbcUrl = config.getRequiredString("nav.db.url", secret = false),
        username = config.getOptionalString("nav.db.username", secret = false),
        password = config.getOptionalString("nav.db.password", secret = true)
    )

    internal val migreringEtterOppstart =
        config.getOptionalString("nav.db.migrering_etter_oppstart", secret = false)?.toBoolean() ?: false

    internal fun getK9SakTopic(): String {
        return config.getOptionalString("nav.kafka.aksjonshendelseTopic", secret = false)
            ?: "k9saksbehandling.k9sak-aksjonspunkthendelse"
    }

    internal fun getK9KlageTopic(): String {
        return config.getOptionalString("nav.kafka.klageTilLosTopic", secret = false)
            ?: "k9saksbehandling.oppgavemeldinger-klage-til-los"
    }

    internal fun getPunsjTopic(): String {
        return config.getOptionalString("nav.kafka.punsjAksjonshendelseTopic", secret = false)
            ?: "k9saksbehandling.punsj-aksjonspunkthendelse-v1"
    }

    internal fun getK9TilbakeTopic(): String {
        return config.getOptionalString("nav.kafka.tilbakekrevingaksjonshendelseTopic", secret = false)
            ?: "k9saksbehandling.tilbakekreving-hendelse-los"
    }

    internal fun getUngSakHendelseTopic(): String {
        return config.getOptionalString("nav.kafka.ungSakTopic", secret = false) ?: ""
    }

    internal fun getUngTilbakeHendelseTopic(): String {
        return config.getOptionalString("nav.kafka.ungTilbakeTopic", secret = false) ?: ""
    }

    internal fun getÅpenStatistikkSakTopic(): String {
        return config.getOptionalString("nav.kafka.åpenStatistikkSakTopic", secret = false)
            ?: ""
    }

    internal fun getÅpenStatistikkBehandlingTopic(): String {
        return config.getOptionalString("nav.kafka.åpenStatistikkBehandlingTopic", secret = false)
            ?: ""
    }

    internal fun getÅpenAvpStatistikkBehandlingTopic(): String {
        return config.getOptionalString("nav.kafka.åpenAvpStatistikkBehandlingTopic", secret = false)
            ?: ""
    }

    internal fun getÅpenUngStatistikkBehandlingTopic(): String {
        return config.getOptionalString("nav.kafka.åpenUngStatistikkBehandlingTopic", secret = false)
            ?: ""
    }

    internal fun getProfileAwareKafkaAivenConfig(): IKafkaConfig {
        val defaultOffsetResetStrategy =
            if (koinProfile.kjørerUtenforNais) OffsetResetStrategy.EARLIEST else OffsetResetStrategy.NONE
        return getKafkaAivenConfig(defaultOffsetResetStrategy)
    }

    internal fun getKafkaAivenConfig(defaultOffsetResetStrategy: OffsetResetStrategy = OffsetResetStrategy.NONE): KafkaAivenConfig {
        val bootstrapServers = config.getRequiredString("nav.kafka_aiven.bootstrap_servers", secret = false)
        val trustStorePath = config.getRequiredString("nav.kafka_aiven.trust_store_path", secret = false)
        val keyStorePath = config.getRequiredString("nav.kafka_aiven.key_store_path", secret = false)
        val credStorePassword = config.getRequiredString("nav.kafka_aiven.credstore_password", secret = true)

        return KafkaAivenConfig(
            applicationId = config.getRequiredString("nav.kafka_aiven.application_id", false),
            bootstrapServers = bootstrapServers,
            trustStore = Pair(trustStorePath, credStorePassword),
            keyStore = Pair(keyStorePath, credStorePassword),
            credStorePassword = credStorePassword,
            defaultOffsetResetStrategy = defaultOffsetResetStrategy,
            unreadyAfterConsumerStoppedIn = unreadyAfterStreamStoppedIn()
        )
    }

    private fun unreadyAfterStreamStoppedIn() = Duration.of(
        config.getRequiredString("nav.kafka.unready_after_stream_stopped_in.amount", secret = false).toLong(),
        ChronoUnit.valueOf(config.getRequiredString("nav.kafka.unready_after_stream_stopped_in.unit", secret = false))
    )

    fun getVaultDbPath(): String {
        return config.getOptionalString("nav.db.vault_mountpath", secret = false)!!
    }

    fun databaseName(): String {
        return "k9-los"
    }
}
