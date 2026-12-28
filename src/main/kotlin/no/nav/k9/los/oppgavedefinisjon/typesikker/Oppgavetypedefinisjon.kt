package no.nav.k9.los.oppgavedefinisjon.typesikker

import no.nav.k9.los.oppgavedefinisjon.oppgavetype.OppgavefeltDto
import no.nav.k9.los.oppgavedefinisjon.oppgavetype.OppgavetypeDto
import no.nav.k9.los.oppgavedefinisjon.oppgavetype.OppgavetyperDto
import no.nav.k9.los.oppgavemottak.feltutlederforlagring.Feltutleder
import kotlin.reflect.KClass

class Oppgavefelt(
    val felt: Felt<*>,
    val visPåOppgave: Boolean,
    val påkrevd: Boolean,
    val defaultverdi: String? = null,
    val feltutlederForLagring: KClass<out Feltutleder>? = null,
)

class Oppgavefeltbygger internal constructor() {
    internal val felter = linkedMapOf<String, Oppgavefelt>()

    /**
     * [defaultverdi] må oppgis når et felt blir påkrevd på en oppgavetype som allerede har oppgaver.
     */
    fun <T : Any> påkrevd(
        felt: Felt<T>,
        visPåOppgave: Boolean = true,
        defaultverdi: T? = null,
        feltutlederForLagring: KClass<out Feltutleder>? = null,
    ) = leggTil(
        Oppgavefelt(
            felt,
            visPåOppgave,
            påkrevd = true,
            defaultverdi = defaultverdi?.let(felt.serialiser),
            feltutlederForLagring = feltutlederForLagring,
        )
    )

    fun <T : Any> valgfri(
        felt: Felt<T>,
        visPåOppgave: Boolean = true,
        defaultverdi: T? = null,
        feltutlederForLagring: KClass<out Feltutleder>? = null,
    ) = leggTil(
        Oppgavefelt(
            felt,
            visPåOppgave,
            påkrevd = false,
            defaultverdi = defaultverdi?.let(felt.serialiser),
            feltutlederForLagring = feltutlederForLagring,
        )
    )

    fun inkluder(sett: Oppgavefeltsett) = sett.felter.forEach(::leggTil)

    private fun leggTil(oppgavefelt: Oppgavefelt) {
        require(oppgavefelt.felt.id !in felter) { "Feltet ${oppgavefelt.felt.id} er lagt til flere ganger" }
        felter[oppgavefelt.felt.id] = oppgavefelt
    }
}

class Oppgavefeltsett(bygg: Oppgavefeltbygger.() -> Unit) {
    val felter: List<Oppgavefelt> = Oppgavefeltbygger().apply(bygg).felter.values.toList()
}

class Oppgavetypedefinisjon(
    val id: String,
    private val behandlingsUrl: ((frontendUrl: String) -> String)?,
    bygg: Oppgavefeltbygger.() -> Unit,
) {
    private val oppgavefelter: Map<String, Oppgavefelt> = Oppgavefeltbygger().apply(bygg).felter

    val felter: Collection<Oppgavefelt> get() = oppgavefelter.values

    fun inneholder(felt: Felt<*>) = oppgavefelter[felt.id]?.felt === felt

    fun tilDto(frontendUrl: String?) = OppgavetypeDto(
        id = id,
        oppgavebehandlingsUrlTemplate = behandlingsUrl?.invoke(
            requireNotNull(frontendUrl) { "Oppgavetype $id har behandlings-URL, men frontendUrl er ikke oppgitt" }
        ),
        oppgavefelter = felter.map {
            OppgavefeltDto(
                it.felt.id,
                visPåOppgave = it.visPåOppgave,
                påkrevd = it.påkrevd,
                defaultverdi = it.defaultverdi,
                feltutlederForLagring = it.feltutlederForLagring?.java?.canonicalName,
            )
        }.toSet(),
    )
}

abstract class Oppgavetypekatalog(private val feltkatalog: Feltkatalog) {
    abstract val oppgavetyper: List<Oppgavetypedefinisjon>

    fun hent(id: String): Oppgavetypedefinisjon =
        oppgavetyper.firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("Oppgavetype $id er ikke definert for ${feltkatalog.område}")

    fun tilDto(frontendUrl: String? = null): OppgavetyperDto =
        katalogTilDto { frontendUrl }

    protected fun katalogTilDto(frontendUrlFor: (Oppgavetypedefinisjon) -> String?): OppgavetyperDto {
        val kjenteFelter = feltkatalog.felter.toSet()
        oppgavetyper.forEach { oppgavetype ->
            val ukjente = oppgavetype.felter.map { it.felt }.filterNot { it in kjenteFelter }
            require(ukjente.isEmpty()) {
                "Oppgavetype ${oppgavetype.id} bruker felt som ikke er registrert i feltkatalogen for ${feltkatalog.område}: $ukjente"
            }
        }
        return OppgavetyperDto(
            område = feltkatalog.område,
            oppgavetyper = oppgavetyper.map { it.tilDto(frontendUrlFor(it)) }.toSet(),
        )
    }
}
