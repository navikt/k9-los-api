package no.nav.k9.los.infrastruktur.abac.cache

import kotliquery.LoanPattern.using
import kotliquery.Row
import kotliquery.TransactionalSession
import kotliquery.queryOf
import kotliquery.sessionOf
import no.nav.k9.los.infrastruktur.db.util.InClauseHjelper
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import java.time.LocalDate
import java.time.LocalDateTime
import javax.sql.DataSource

class PepCacheRepository(
    val dataSource: DataSource
) {
    fun hentOppgaverMedStatusOgPepCacheEldreEnn(
        tidspunkt: LocalDateTime = LocalDateTime.now(),
        antall: Int = 1,
        status: Set<Oppgavestatus>,
        tx: TransactionalSession,
        unntattEksternIder: Set<String> = emptySet(),
    ): List<PepCacheInput> {
        val statusParametre = InClauseHjelper.tilParameternavn(status, "status")
        val unntak = if (unntattEksternIder.isEmpty()) "" else
            "AND o.oppgave_ekstern_id NOT IN (${InClauseHjelper.tilParameternavn(unntattEksternIder, "unntatt")})"
        val query = """
                    SELECT o.oppgave_ekstern_id, o.omrade_ekstern_id, opc.oppdatert as forrige_oppdatert,
                    ${feltverdi("saksnummer")} as saksnummer,
                    ${feltverdi("aktorId")} as aktor_id,
                    ${feltverdi("pleietrengendeAktorId")} as pleietrengende_aktor_id,
                    ${feltverdi("relatertPartAktorid")} as relatert_part_aktor_id
                    FROM oppgave_v3_part o 
                    LEFT JOIN OPPGAVE_PEP_CACHE opc ON (o.oppgave_ekstern_id = opc.ekstern_id AND opc.omrade = o.omrade_ekstern_id)
                    WHERE o.oppgavestatus IN ($statusParametre)
                    AND (opc.oppdatert is null OR opc.oppdatert < :grense)
                    $unntak
                    ORDER BY opc.oppdatert NULLS FIRST
                    LIMIT :limit
                """.trimIndent()
        return tx.run(
            queryOf(
                query,
                buildMap {
                    put("grense", tidspunkt)
                    put("limit", antall)
                    putAll(InClauseHjelper.parameternavnTilVerdierMap(status.map { it.kode }, "status"))
                    if (unntattEksternIder.isNotEmpty()) {
                        putAll(InClauseHjelper.parameternavnTilVerdierMap(unntattEksternIder, "unntatt"))
                    }
                }
            ).map { it.tilPepCacheInput() }.asList
        )
    }

    /**
     * Lukkede oppgaver i [område] med PEP-cache eldre enn [grense], eldste oppdatering først. Oppgaver uten cache kommer aller først.
     * Blar med [etter] som nøkkel, slik at oppgaver som feilet ikke hentes på nytt i neste batch.
     */
    fun hentLukkedeOppgaverMedPepCacheEldreEnn(
        område: Områder,
        grense: LocalDateTime,
        ferdigstiltFom: LocalDate?,
        ferdigstiltTom: LocalDate?,
        etter: PepCacheMarkør,
        antall: Int,
        tx: TransactionalSession
    ): List<PepCacheLukketOppgave> {
        val query = """
                    SELECT o.id, o.oppgave_ekstern_id, o.omrade_ekstern_id, opc.oppdatert as forrige_oppdatert,
                    COALESCE(opc.oppdatert, :aldri) as sortert_oppdatert,
                    ${feltverdi("saksnummer")} as saksnummer,
                    ${feltverdi("aktorId")} as aktor_id,
                    ${feltverdi("pleietrengendeAktorId")} as pleietrengende_aktor_id,
                    ${feltverdi("relatertPartAktorid")} as relatert_part_aktor_id
                    ${lukkedeOppgaverFraOgFilter(ferdigstiltFom, ferdigstiltTom)}
                    AND (COALESCE(opc.oppdatert, :aldri), o.id) > (:markorOppdatert, :markorId)
                    ORDER BY COALESCE(opc.oppdatert, :aldri), o.id
                    LIMIT :limit
                """.trimIndent()
        return tx.run(
            queryOf(
                query,
                lukkedeOppgaverParametre(område, grense, ferdigstiltFom, ferdigstiltTom) + mapOf(
                    "aldri" to PepCacheMarkør.ALDRI_OPPDATERT,
                    "markorOppdatert" to etter.oppdatert,
                    "markorId" to etter.id,
                    "limit" to antall,
                )
            ).map { row ->
                PepCacheLukketOppgave(
                    markør = PepCacheMarkør(row.localDateTime("sortert_oppdatert"), row.long("id")),
                    input = row.tilPepCacheInput(),
                )
            }.asList
        )
    }

    /**
     * Feltverdier slås opp bare på oppgave-id. Status og ferdigstilt dato på feltradene oppdateres ikke
     * når bare oppgaven endrer status, så de kan ikke brukes i oppslaget.
     */
    private fun feltverdi(felt: String) =
        "(select ov.verdi from oppgavefelt_verdi_part ov where ov.oppgave_id = o.id AND ov.feltdefinisjon_ekstern_id = '$felt')"

    private fun Row.tilPepCacheInput() = PepCacheInput(
        eksternId = string("oppgave_ekstern_id"),
        saksnummer = stringOrNull("saksnummer"),
        aktører = listOfNotNull(
            stringOrNull("aktor_id"),
            stringOrNull("pleietrengende_aktor_id"),
            stringOrNull("relatert_part_aktor_id")
        ),
        område = Områder.fraEksternId(string("omrade_ekstern_id")),
        forrigeOppdatert = localDateTimeOrNull("forrige_oppdatert"),
    )

    fun tellLukkedeOppgaverMedPepCacheEldreEnn(
        område: Områder,
        grense: LocalDateTime,
        ferdigstiltFom: LocalDate?,
        ferdigstiltTom: LocalDate?,
        tx: TransactionalSession
    ): Long {
        return tx.run(
            queryOf(
                "SELECT count(*) as antall ${lukkedeOppgaverFraOgFilter(ferdigstiltFom, ferdigstiltTom)}",
                lukkedeOppgaverParametre(område, grense, ferdigstiltFom, ferdigstiltTom)
            ).map { it.long("antall") }.asSingle
        ) ?: 0
    }

    private fun lukkedeOppgaverFraOgFilter(ferdigstiltFom: LocalDate?, ferdigstiltTom: LocalDate?) = """
        FROM oppgave_v3_part o
        LEFT JOIN OPPGAVE_PEP_CACHE opc ON (o.oppgave_ekstern_id = opc.ekstern_id AND opc.omrade = o.omrade_ekstern_id)
        WHERE o.oppgavestatus = 'LUKKET'
        AND o.omrade_ekstern_id = :omrade
        ${if (ferdigstiltFom != null) "AND o.ferdigstilt_dato >= :fom" else ""}
        ${if (ferdigstiltTom != null) "AND o.ferdigstilt_dato <= :tom" else ""}
        AND (opc.oppdatert is null OR opc.oppdatert < :grense)
    """.trimIndent()

    private fun lukkedeOppgaverParametre(
        område: Områder,
        grense: LocalDateTime,
        ferdigstiltFom: LocalDate?,
        ferdigstiltTom: LocalDate?,
    ) =
        buildMap<String, Any> {
            put("omrade", område.eksternId)
            ferdigstiltFom?.let { put("fom", it) }
            ferdigstiltTom?.let { put("tom", it) }
            put("grense", grense)
        }

    fun lagre(cache: PepCache, tx: TransactionalSession) {
        tx.run(
            queryOf("""
                INSERT INTO OPPGAVE_PEP_CACHE (omrade, ekstern_id, kode6, kode7, egen_ansatt, kode7_eller_egen_ansatt, oppdatert)
                VALUES(:omrade, :ekstern_id, :kode6, :kode7, :egen_ansatt, :kode7_eller_egen_ansatt, :oppdatert)
                ON CONFLICT ON CONSTRAINT pep_omrade_eksternid
                DO UPDATE SET 
                    omrade = :omrade, 
                    ekstern_id = :ekstern_id, 
                    kode6 = :kode6, 
                    kode7 = :kode7,
                    egen_ansatt = :egen_ansatt,
                    kode7_eller_egen_ansatt = :kode7_eller_egen_ansatt,
                    oppdatert = :oppdatert
            """, mapOf(
                "omrade" to cache.område.eksternId,
                "ekstern_id" to cache.eksternId,
                "kode6" to cache.kode6,
                "kode7" to cache.kode7,
                "egen_ansatt" to cache.egenAnsatt,
                "kode7_eller_egen_ansatt" to (cache.kode7 || cache.egenAnsatt),
                "oppdatert" to cache.oppdatert
            )).asUpdate
        )
    }

    /**
     * Lagrer bare hvis raden ikke er endret siden [forrigeOppdatert] ble lest, ellers kan et eldre pdp-svar
     * overskrive det eventflyten har lagret i mellomtiden. Uten [forrigeOppdatert] lagres bare hvis raden fortsatt mangler.
     * Returnerer false hvis ingenting ble lagret.
     */
    fun lagreHvisUendret(cache: PepCache, forrigeOppdatert: LocalDateTime?, tx: TransactionalSession): Boolean {
        val sql = if (forrigeOppdatert == null) """
                INSERT INTO OPPGAVE_PEP_CACHE (omrade, ekstern_id, kode6, kode7, egen_ansatt, kode7_eller_egen_ansatt, oppdatert)
                VALUES(:omrade, :ekstern_id, :kode6, :kode7, :egen_ansatt, :kode7_eller_egen_ansatt, :oppdatert)
                ON CONFLICT ON CONSTRAINT pep_omrade_eksternid DO NOTHING
            """ else """
                UPDATE OPPGAVE_PEP_CACHE SET
                    kode6 = :kode6,
                    kode7 = :kode7,
                    egen_ansatt = :egen_ansatt,
                    kode7_eller_egen_ansatt = :kode7_eller_egen_ansatt,
                    oppdatert = :oppdatert
                WHERE omrade = :omrade AND ekstern_id = :ekstern_id AND oppdatert = :forrige_oppdatert
            """
        return tx.run(
            queryOf(
                sql, mapOf(
                    "omrade" to cache.område.eksternId,
                    "ekstern_id" to cache.eksternId,
                    "kode6" to cache.kode6,
                    "kode7" to cache.kode7,
                    "egen_ansatt" to cache.egenAnsatt,
                    "kode7_eller_egen_ansatt" to (cache.kode7 || cache.egenAnsatt),
                    "oppdatert" to cache.oppdatert,
                    "forrige_oppdatert" to forrigeOppdatert,
                )
            ).asUpdate
        ) > 0
    }

    fun slett(område: Områder, eksternId: String, tx: TransactionalSession) {
        tx.run(
            queryOf("""
                    DELETE FROM OPPGAVE_PEP_CACHE WHERE omrade = :omrade AND ekstern_id = :ekstern_id 
                """, mapOf(
                    "omrade" to område.eksternId,
                    "ekstern_id" to eksternId
                )
            ).asUpdate
        )
    }

    fun hent(område: Områder, eksternId: String): PepCache? {
        return using(sessionOf(dataSource)) {
            it.transaction { tx -> hent(område, eksternId, tx) }
        }
    }

    fun hentKode6Status(område: Områder, eksterneIder: Set<String>): Map<String, Boolean> {
        if (eksterneIder.isEmpty()) return emptyMap()
        return using(sessionOf(dataSource)) { session ->
            eksterneIder.chunked(1000).flatMap { batch ->
                val idParametre = InClauseHjelper.tilParameternavn(batch, "eksternId")
                session.run(
                    queryOf(
                        "SELECT ekstern_id, kode6 FROM oppgave_pep_cache WHERE omrade = :omrade AND ekstern_id IN ($idParametre)",
                        InClauseHjelper.parameternavnTilVerdierMap(batch, "eksternId") + ("omrade" to område.eksternId),
                    ).map { it.string("ekstern_id") to it.boolean("kode6") }.asList
                )
            }.toMap()
        }
    }

    fun hent(område: Områder, eksternId: String, tx: TransactionalSession): PepCache? {
        return tx.run(
            queryOf("""
                    SELECT omrade, ekstern_id, kode6, kode7, egen_ansatt, oppdatert
                    FROM OPPGAVE_PEP_CACHE WHERE omrade = :omrade AND ekstern_id = :ekstern_id
                """, mapOf(
                    "omrade" to område.eksternId,
                    "ekstern_id" to eksternId
                )
            ).map { it.tilPepCache() }.asSingle
        )
    }


    private fun Row.tilPepCache() = PepCache(
        område = Områder.fraEksternId(string("omrade")),
        eksternId = string("ekstern_id"),
        kode6 = boolean("kode6"),
        kode7 = boolean("kode7"),
        egenAnsatt = boolean("egen_ansatt"),
        oppdatert = localDateTime("oppdatert"),
    )
}


data class PepCache(
    val eksternId: String,
    val område: Områder,
    val kode6: Boolean,
    val kode7: Boolean,
    val egenAnsatt: Boolean,
    val oppdatert: LocalDateTime
) {
    fun oppdater(kode6: Boolean, kode7: Boolean, egenAnsatt: Boolean): PepCache {
        return copy(
            kode6 = kode6,
            kode7 = kode7,
            egenAnsatt = egenAnsatt,
            oppdatert = LocalDateTime.now()
        )
    }
}
