alter table oppgave_pep_cache
    add column kode7 boolean,
    add column egen_ansatt boolean;

update oppgave_pep_cache
set kode7 = kode7_eller_egen_ansatt,
    egen_ansatt = kode7_eller_egen_ansatt;

alter table oppgave_pep_cache
    alter column kode7 set not null,
    alter column egen_ansatt set not null;

-- Fjern triggeren og funksjonen sammen med den gamle kolonnen når ingen gamle poder bruker den.
create function synkroniser_oppgave_pep_cache_flagg() returns trigger
    language plpgsql
as $$
begin
    if tg_op = 'INSERT' then
        if new.kode7 is null and new.egen_ansatt is null then
            -- Gamle poder skriver bare det kombinerte flagget.
            new.kode7 := new.kode7_eller_egen_ansatt;
            new.egen_ansatt := new.kode7_eller_egen_ansatt;
        end if;
    elsif new.kode7_eller_egen_ansatt is distinct from old.kode7_eller_egen_ansatt then
        new.kode7 := new.kode7_eller_egen_ansatt;
        new.egen_ansatt := new.kode7_eller_egen_ansatt;
    end if;

    -- Nye poder skriver bare de separate flaggene.
    new.kode7_eller_egen_ansatt := new.kode7 or new.egen_ansatt;
    return new;
end;
$$;

create trigger synkroniser_oppgave_pep_cache_flagg
    before insert or update on oppgave_pep_cache
    for each row execute function synkroniser_oppgave_pep_cache_flagg();
