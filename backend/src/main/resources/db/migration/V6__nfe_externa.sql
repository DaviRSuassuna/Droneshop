ALTER TABLE public.nota_fiscal
    ADD COLUMN id_externo VARCHAR(50),
    ADD COLUMN situacao BIGINT NOT NULL DEFAULT 2 CHECK (situacao IN (1, 2, 3)),
    ALTER COLUMN numero DROP NOT NULL,
    ALTER COLUMN serie DROP NOT NULL,
    ALTER COLUMN chave_acesso DROP NOT NULL,
    ALTER COLUMN data_emissao DROP NOT NULL;
