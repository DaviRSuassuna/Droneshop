ALTER TABLE public.entrega
    ADD COLUMN id_servico_frete INTEGER,
    ADD COLUMN id_etiqueta_frete VARCHAR(36),
    ADD COLUMN url_etiqueta_frete VARCHAR(500);
