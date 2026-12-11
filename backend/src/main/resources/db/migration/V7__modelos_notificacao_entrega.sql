INSERT INTO public.template_notificacao (codigo, assunto, corpotemplate, versao, ativo, categoria, variaveis, datacadastro)
SELECT modelo.codigo, modelo.assunto, modelo.corpotemplate, modelo.versao, modelo.ativo,
       modelo.categoria, modelo.variaveis, modelo.datacadastro
FROM (VALUES
    ('PEDIDO_CONFIRMADO', 'Pedido {{numeroPedido}} confirmado', '<p>Olá {{nome}},</p><p>recebemos o seu pedido {{numeroPedido}}, no valor de R$ {{valorTotal}}. Avisaremos assim que o pagamento for aprovado.</p><p>Aeria Drones</p>', 1, true, 1, 'nome,numeroPedido,valorTotal', now()),
    ('PAGAMENTO_APROVADO', 'Pagamento do pedido {{numeroPedido}} aprovado', '<p>Olá {{nome}},</p><p>o pagamento do pedido {{numeroPedido}} foi aprovado. Já estamos separando os itens.</p><p>Aeria Drones</p>', 1, true, 1, 'nome,numeroPedido,valorTotal', now()),
    ('PEDIDO_ENVIADO', 'Pedido {{numeroPedido}} enviado', '<p>Olá {{nome}},</p><p>o pedido {{numeroPedido}} saiu para entrega. Acompanhe o rastreio na sua conta.</p><p>Aeria Drones</p>', 1, true, 1, 'nome,numeroPedido,valorTotal', now()),
    ('RASTREIO_ATUALIZADO', 'Pedido {{numeroPedido}}: {{descricao}}', '<p>Olá {{nome}},</p><p>{{descricao}}. Localização: {{localizacao}}. Código de rastreio: {{codigoRastreio}}.</p><p><a href="{{linkPedido}}">Acompanhe seu pedido</a>.</p><p>Aeria Drones</p>', 1, true, 1, 'nome,numeroPedido,descricao,localizacao,codigoRastreio,linkPedido', now()),
    ('NOTA_FISCAL_DISPONIVEL', 'Nota fiscal do pedido {{numeroPedido}} disponível', '<p>Olá {{nome}},</p><p>Seu pedido {{numeroPedido}} foi entregue. A nota fiscal nº {{numeroNota}} está disponível na sua conta.</p><p><a href="{{linkPedido}}">Acesse seu pedido para baixar a nota fiscal</a>.</p><p>Aeria Drones</p>', 1, true, 1, 'nome,numeroPedido,numeroNota,linkPedido', now()),
    ('CHAMADO_RESPONDIDO', 'Resposta no chamado {{protocolo}}', '<p>Olá {{nome}},</p><p>respondemos o seu chamado {{protocolo}} ({{assunto}}). Veja a resposta na sua conta.</p><p>Aeria Drones</p>', 1, true, 1, 'nome,protocolo,assunto', now()),
    ('CARRINHO_ABANDONADO', 'Seus itens ainda estão no carrinho', '<p>Olá {{nome}},</p><p>você deixou itens no carrinho. Eles continuam esperando por você na Aeria Drones.</p><p><small>Não quer mais receber este e-mail? <a href="{{linkDescadastro}}">Descadastre-se</a>.</small></p>', 1, true, 2, 'nome,linkDescadastro', now())
) AS modelo(codigo, assunto, corpotemplate, versao, ativo, categoria, variaveis, datacadastro)
WHERE NOT EXISTS (
    SELECT 1
    FROM public.template_notificacao existente
    WHERE existente.codigo = modelo.codigo AND existente.versao = modelo.versao
);
