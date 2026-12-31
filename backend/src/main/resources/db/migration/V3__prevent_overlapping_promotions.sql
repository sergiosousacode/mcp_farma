CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE promocao
    ADD CONSTRAINT promocao_ativa_sem_sobreposicao
    EXCLUDE USING gist (
        produto_id WITH =,
        (tstzrange(inicio, fim, '[)')) WITH &&
    ) WHERE (ativa);
