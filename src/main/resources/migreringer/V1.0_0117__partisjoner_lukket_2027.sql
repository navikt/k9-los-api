CREATE TABLE oppgave_v3_lukket_2027_part
    PARTITION OF oppgave_v3_lukket_part
    FOR VALUES FROM ('2027-01-01') TO ('2028-01-01');

CREATE TABLE oppgavefelt_verdi_lukket_2027_part
    PARTITION OF oppgavefelt_verdi_lukket_part
    FOR VALUES FROM ('2027-01-01') TO ('2028-01-01');
