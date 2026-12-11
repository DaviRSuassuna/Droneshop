ALTER TABLE public.pedido ADD COLUMN documento_pagador varchar(14);
ALTER TABLE public.pagamento ADD COLUMN documento_pagador varchar(14);
ALTER TABLE public.cartao_salvo ADD COLUMN documento_pagador varchar(14),
    ADD COLUMN id_cliente_gateway varchar(120);

UPDATE public.cartao_salvo AS cartao
SET documento_pagador = perfil.documento,
    id_cliente_gateway = perfil.id_cliente_gateway
FROM public.perfil_cliente AS perfil
WHERE perfil.id = cartao.id_perfil_cliente;
