-- Carga de dados da trilha B (catalogo, administracao, atendimento e notificacao). Ver docs/agentes/README.md.
-- Carregada depois de import.sql e antes de import-a.sql.
-- Regras para as duas trilhas não colidirem:
--   * sem id fixo: deixe a sequence gerar;
--   * referência a outro registro por chave natural, com subconsulta
--     (ex.: (select id from produto where sku = 'DRN-FX2P')), nunca pelo número do id;
--   * só referencie dados do import.sql ou deste arquivo.

-- #87: foto principal dos produtos de exemplo (fotos do protótipo em midias-carga/, um arquivo por produto
-- para a exclusão de uma mídia não apagar a foto de outro;
-- copiadas para o armazenamento na subida por CargaMidias). tipo 1 = IMAGEM.
insert into midia_produto (id_produto, tipo, url, principal, ordem, alt_text, dataCadastro)
select p.id, 1, '/midias/arquivos/' || f.arquivo, true, 1, p.nome, now()
from produto p join (values
    ('DRN-FX2P-0042', '3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d01.webp'),
    ('DRN-FX2S-0041', '3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d02.webp'),
    ('DRN-FX2P-0042-FLY', '3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d03.webp'),
    ('DRN-NM3-0038', '3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d04.webp'),
    ('DRN-NM3C-0039', '3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d05.webp'),
    ('DRN-HSP-0015', '3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d06.webp')
) as f(sku, arquivo) on f.sku = p.sku;

-- #84: peso do item em gramas (diferente do peso da embalagem, RN18), sugestão na página dos
-- drones compatíveis e o kit Fly More na página Ofertas.
update acessorio a set peso_item_g = v.peso, sugerir_nos_compativeis = v.sugerir
from produto p join (values
    ('ACC-BFX2-0101', 335, true),
    ('ACC-BNMP-0102', 80, true),
    ('ACC-BAA-0103', 8500, true),
    ('ACC-HFX2-0201', 20, true),
    ('ACC-HNM-0202', 9, true)
) as v(sku, peso, sugerir) on v.sku = p.sku
where a.id = p.id;
update kit set exibir_em_ofertas = true where id = (select id from produto where sku = 'DRN-FX2P-0042-FLY');

-- #32: templates de e-mail (versão 1). Verificação de e-mail e recuperação de senha ficam com o Keycloak (D56).
insert into template_notificacao (codigo, assunto, corpoTemplate, versao, ativo, categoria, variaveis, dataCadastro)
select modelo.*
from (values
('PEDIDO_CONFIRMADO', 'Pedido {{numeroPedido}} confirmado', '<p>Olá {{nome}},</p><p>recebemos o seu pedido {{numeroPedido}}, no valor de R$ {{valorTotal}}. Avisaremos assim que o pagamento for aprovado.</p><p>Aeria Drones</p>', 1, true, 1, 'nome,numeroPedido,valorTotal', now()),
('PAGAMENTO_APROVADO', 'Pagamento do pedido {{numeroPedido}} aprovado', '<p>Olá {{nome}},</p><p>o pagamento do pedido {{numeroPedido}} foi aprovado. Já estamos separando os itens.</p><p>Aeria Drones</p>', 1, true, 1, 'nome,numeroPedido,valorTotal', now()),
('PEDIDO_ENVIADO', 'Pedido {{numeroPedido}} enviado', '<p>Olá {{nome}},</p><p>o pedido {{numeroPedido}} saiu para entrega. Acompanhe o rastreio na sua conta.</p><p>Aeria Drones</p>', 1, true, 1, 'nome,numeroPedido,valorTotal', now()),
('RASTREIO_ATUALIZADO', 'Pedido {{numeroPedido}}: {{descricao}}', '<p>Olá {{nome}},</p><p>{{descricao}}. Localização: {{localizacao}}. Código de rastreio: {{codigoRastreio}}.</p><p><a href="{{linkPedido}}">Acompanhe seu pedido</a>.</p><p>Aeria Drones</p>', 1, true, 1, 'nome,numeroPedido,descricao,localizacao,codigoRastreio,linkPedido', now()),
('NOTA_FISCAL_DISPONIVEL', 'Nota fiscal do pedido {{numeroPedido}} disponível', '<p>Olá {{nome}},</p><p>Seu pedido {{numeroPedido}} foi entregue. A nota fiscal nº {{numeroNota}} está disponível na sua conta.</p><p><a href="{{linkPedido}}">Acesse seu pedido para baixar a nota fiscal</a>.</p><p>Aeria Drones</p>', 1, true, 1, 'nome,numeroPedido,numeroNota,linkPedido', now()),
('DEVOLUCAO_ATUALIZADA', 'Sua solicitação de devolução foi atualizada', '<p>Olá {{nome}},</p><p>a devolução do pedido {{numeroPedido}} está agora como {{status}}.</p><p>Aeria Drones</p>', 1, true, 1, 'nome,numeroPedido,status', now()),
('CHAMADO_RESPONDIDO', 'Resposta no chamado {{protocolo}}', '<p>Olá {{nome}},</p><p>respondemos o seu chamado {{protocolo}} ({{assunto}}). Veja a resposta na sua conta.</p><p>Aeria Drones</p>', 1, true, 1, 'nome,protocolo,assunto', now()),
('CARRINHO_ABANDONADO', 'Seus itens ainda estão no carrinho', '<p>Olá {{nome}},</p><p>você deixou itens no carrinho. Eles continuam esperando por você na Aeria Drones.</p><p><small>Não quer mais receber este e-mail? <a href="{{linkDescadastro}}">Descadastre-se</a>.</small></p>', 1, true, 2, 'nome,linkDescadastro', now())
) as modelo(codigo, assunto, corpoTemplate, versao, ativo, categoria, variaveis, dataCadastro)
where not exists (
    select 1 from template_notificacao existente
    where existente.codigo = modelo.codigo and existente.versao = modelo.versao
);

-- Marcas e subcategorias da vitrine.
update marca set status = 2 where slug = 'sparrow';
insert into marca (nome, slug, pais_origem, site_oficial, descricao, logo_url, status, destacar_home) values
    ('Aeria', 'aeria', 'Brasil', null, 'Linha própria de acessórios da Aeria Drones.', 'https://cdn.aeriadrones.com/marcas/aeria.png', 2, false),
    ('DJI', 'dji', 'China', 'https://www.dji.com/', null, '/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d65.svg', 2, false);
update subcategoria set status = 2 where slug = 'helices';
insert into subcategoria (nome, slug, id_categoria, ordem_exibicao, descricao, status)
select 'Transporte e controle', 'transporte-e-controle', c.id, 3, 'Maletas, mochilas, filtros, controles e peças de câmera.', 2
from categoria c where c.slug = 'pecas-e-energia';

update produto set status = 2 where sku in ('DRN-VFR-0027', 'DRN-SKD-0009', 'DRN-NM3C-0039');
update produto set nome = 'Sparrow Kids', slug = 'sparrow-kids', descricao_curta = 'Drone leve para iniciantes, com proteção nas hélices.',
    preco = 890.00, custo_aquisicao = round(890.00 * 0.65, 2) where sku = 'DRN-SKD-0009';
update produto set preco = 4790.00, custo_aquisicao = round(4790.00 * 0.65, 2) where sku = 'DRN-NM3-0038';
update drone set resolucao_video = '4K 60' where id in (select id from produto where sku in ('DRN-FX2P-0042', 'DRN-HSP-0015'));
update drone set resolucao_video = '4K 30' where id in (select id from produto where sku in ('DRN-NM3-0038', 'DRN-NM3C-0039'));
update drone set resolucao_video = '2.7K' where id = (select id from produto where sku = 'DRN-SKD-0009');
-- o Combo entrou ativo: recebe saldo inicial por movimento (RF14)
update produto set estoque_fisico = 8 where sku = 'DRN-NM3C-0039';
insert into movimento_estoque (id_produto, tipo, origem, quantidade, saldo_resultante, observacao, id_autor, dataCadastro)
select p.id, 1, 1, 8, 8, 'Saldo inicial', (select id from usuario where email = 'admin@aeria.com.br'), now()
from produto p where p.sku = 'DRN-NM3C-0039';

-- descrição curta = linha de especificação do card de acessório
update produto p set descricao_curta = v.texto
from (values
    ('ACC-BFX2-0101', '5.000 mAh · 43 min'),
    ('ACC-BNMP-0102', '3.850 mAh · 34 min'),
    ('ACC-BAA-0103', '20.000 mAh · alta descarga'),
    ('ACC-HFX2-0201', 'Par de baixo ruído'),
    ('ACC-HNM-0202', 'Jogo com 4 hélices')
) as v(sku, texto) where p.sku = v.sku;

-- Os acessórios de pedidos ficam inativos (D24), exceto a bateria que compõe o kit Fly More.
update produto set status = 3 where sku in ('ACC-BNMP-0102', 'ACC-BAA-0103', 'ACC-HFX2-0201', 'ACC-HNM-0202');

-- A hélice FPV vinha do import.sql e não consta nos pedidos nem no kit da carga.
delete from acessorio_compativel where id_acessorio = (select id from produto where sku = 'ACC-HFPV-0203');
delete from movimento_estoque where id_produto = (select id from produto where sku = 'ACC-HFPV-0203');
delete from acessorio where id = (select id from produto where sku = 'ACC-HFPV-0203');
delete from produto where sku = 'ACC-HFPV-0203';

-- Preços e saldos de vitrine. Embalagens em kg e comprimento x largura x altura em cm.
insert into produto (tipo, nome, sku, descricao_curta, id_marca, id_subcategoria, id_fornecedor, status, destaque, slug, garantia_meses,
    estoque_minimo, ordem_no_grupo, preco, custo_aquisicao, estoque_fisico, peso_embalagem_kg, comprimento_embalagem_cm, largura_embalagem_cm, altura_embalagem_cm)
select v.tipo, v.nome, v.sku, v.curta, m.id, s.id,
       (select id from fornecedor where cnpj = '12345678000195'), 2, false, v.slug, 12,
       3, 0, v.preco, round(v.preco * 0.65, 2), v.estoque, v.peso, v.comprimento, v.largura, v.altura
from (values
    (1, 'DJI Mini 4 Pro', 'DRN-DJI-M4P', 'Drone dobrável com vídeo 4K e sensores omnidirecionais.', 'dji', 'compactos-e-fpv', 'dji-mini-4-pro', 7499.00, 24, 0.900, 22, 18, 10),
    (1, 'DJI Mavic Air 2', 'DRN-DJI-MA2', 'Drone dobrável com fotos de até 48 MP e vídeo 4K.', 'dji', 'compactos-e-fpv', 'dji-mavic-air-2', 6290.00, 18, 1.600, 30, 24, 12),
    (1, 'DJI Mavic 2 Pro', 'DRN-DJI-M2P', 'Drone dobrável com câmera Hasselblad de 20 MP.', 'dji', 'compactos-e-fpv', 'dji-mavic-2-pro', 9990.00, 12, 1.600, 30, 24, 12),
    (1, 'DJI Phantom 3 Advanced', 'DRN-DJI-P3A', 'Drone com vídeo 2.7K e posicionamento GPS e GLONASS.', 'dji', 'compactos-e-fpv', 'dji-phantom-3-advanced', 3490.00, 14, 2.800, 45, 35, 22),
    (1, 'DJI Phantom 3 Standard', 'DRN-DJI-P3S', 'Drone com vídeo 2.7K e estabilização em três eixos.', 'dji', 'compactos-e-fpv', 'dji-phantom-3-standard', 2690.00, 14, 2.800, 45, 35, 22),
    (1, 'DJI Phantom 2 Vision+', 'DRN-DJI-P2V', 'Drone com câmera de 14 MP e vídeo Full HD.', 'dji', 'compactos-e-fpv', 'dji-phantom-2-vision-plus', 1990.00, 10, 2.800, 45, 35, 22),
    (2, 'Bateria inteligente de voo', 'ACC-AER-BAT', 'Bateria de reposição para voos com drone.', 'aeria', 'baterias', 'bateria-inteligente', 899.00, 24, 0.500, 16, 10, 6),
    (2, 'Controle com tela integrada', 'ACC-AER-CTL', 'Controle remoto com monitor integrado.', 'aeria', 'transporte-e-controle', 'controle-tela', 2499.00, 16, 0.900, 24, 16, 10),
    (2, 'Hélices de troca rápida (par)', 'ACC-AER-HEL', 'Par de hélices dobráveis de encaixe rápido.', 'aeria', 'helices', 'helices-troca-rapida', 129.00, 30, 0.200, 18, 12, 4),
    (2, 'Hub de carregamento para 3 baterias', 'ACC-AER-HUB', 'Hub de três posições com indicadores LED.', 'aeria', 'baterias', 'hub-carregamento', 499.00, 20, 0.600, 18, 14, 6),
    (2, 'Maleta rígida com espuma', 'ACC-AER-MAL', 'Maleta com espuma recortada para transporte.', 'aeria', 'transporte-e-controle', 'maleta-rigida', 699.00, 15, 2.500, 48, 36, 18),
    (2, 'Mochila técnica para drone', 'ACC-AER-MOC', 'Mochila para transportar drone e acessórios.', 'aeria', 'transporte-e-controle', 'mochila-drone', 459.00, 18, 1.400, 50, 32, 20),
    (2, 'Kit de filtros ND (4 peças)', 'ACC-AER-FND', 'Quatro filtros de densidade neutra com estojo.', 'aeria', 'transporte-e-controle', 'filtros-nd', 349.00, 25, 0.200, 18, 12, 4),
    (2, 'Óculos FPV', 'ACC-AER-FPV', 'Óculos de vídeo para pilotagem em primeira pessoa.', 'aeria', 'transporte-e-controle', 'oculos-fpv', 3299.00, 12, 0.900, 24, 18, 12),
    (2, 'Protetor de hélices', 'ACC-AER-PRO', 'Anel de proteção encaixável para hélices.', 'aeria', 'helices', 'protetor-helices', 189.00, 26, 0.200, 18, 12, 4),
    (2, 'Base de pouso dobrável', 'ACC-AER-BAS', 'Base circular dobrável para pousos e decolagens.', 'aeria', 'transporte-e-controle', 'base-pouso', 159.00, 24, 0.800, 30, 30, 4)
) as v(tipo, nome, sku, curta, marca, subcategoria, slug, preco, estoque, peso, comprimento, largura, altura)
join marca m on m.slug = v.marca
join subcategoria s on s.slug = v.subcategoria;

-- Fichas DJI na configuração padrão. Alcance e tempo de carga variam com a região ou os acessórios.
-- https://www.dji.com/mini-4-pro/specs
-- https://www.dji.com/mavic-air-2/specs
-- https://www.dji.com/mavic-2/info
-- https://www.dji.com/support/product/phantom-3-adv
-- https://www.dji.com/support/product/phantom-3-standard
-- https://www-v1.dji.com/li/phantom-2-vision-plus/spec.html
insert into drone (id, peso_gramas, dimensoes_dobrado, dimensoes_aberto, autonomia_minutos, velocidade_maxima_kmh,
    resolucao_foto_mp, tipo_sensor, resolucao_video, estabilizacao, tipo_bateria, capacidade_bateria_mah, gps_integrado, sensores_anticolisao, exige_registro_anac, classe_anac)
select p.id, v.peso, v.dobrado, v.aberto, v.autonomia, v.velocidade,
       v.foto, v.sensor, v.video, 'Gimbal 3 eixos', v.bateria, v.mah, true, v.anticolisao, v.anac, v.classe
from produto p join (values
    ('DRN-DJI-M4P', 249, '14,8x9,4x6,4', '29,8x37,3x10,1', 34, 58, 48, 'CMOS 1/1.3"', '4K 60', 'Li-ion', 2590, true, false, null),
    ('DRN-DJI-MA2', 570, '18x9,7x8,4', '18,3x25,3x7,7', 34, 68, 48, 'CMOS 1/2"', '4K 60', 'LiPo 3S', 3500, true, true, 'Classe 3'),
    ('DRN-DJI-M2P', 907, '21,4x9,1x8,4', '32,2x24,2x8,4', 31, 72, 20, 'CMOS 1"', '4K 30', 'LiPo 4S', 3850, true, true, 'Classe 3'),
    ('DRN-DJI-P3A', 1280, null, null, 23, 58, 12, 'CMOS 1/2.3"', '2.7K', 'LiPo 4S', 4480, false, true, 'Classe 3'),
    ('DRN-DJI-P3S', 1216, null, null, 25, 58, 12, 'CMOS 1/2.3"', '2.7K', 'LiPo 4S', 4480, false, true, 'Classe 3'),
    ('DRN-DJI-P2V', 1242, null, null, null, 54, 14, null, '1080p', 'LiPo', 5200, false, true, 'Classe 3')
) as v(sku, peso, dobrado, aberto, autonomia, velocidade, foto, sensor, video, bateria, mah, anticolisao, anac, classe) on v.sku = p.sku;

insert into acessorio (id, tipo_acessorio)
select p.id, v.tipo
from produto p join (values
    ('ACC-AER-BAT', 'Bateria'), ('ACC-AER-CTL', 'Controle'), ('ACC-AER-HEL', 'Hélice'),
    ('ACC-AER-HUB', 'Carregador'), ('ACC-AER-MAL', 'Maleta'), ('ACC-AER-MOC', 'Mochila'),
    ('ACC-AER-FND', 'Filtro'), ('ACC-AER-FPV', 'Óculos FPV'), ('ACC-AER-PRO', 'Protetor de hélices'),
    ('ACC-AER-BAS', 'Base de pouso')
) as v(sku, tipo) on v.sku = p.sku;

insert into movimento_estoque (id_produto, tipo, origem, quantidade, saldo_resultante, observacao, id_autor, dataCadastro)
select p.id, 1, 1, p.estoque_fisico, p.estoque_fisico, 'Saldo inicial', (select id from usuario where email = 'admin@aeria.com.br'), now()
from produto p where p.sku like 'DRN-DJI-%' or p.sku like 'ACC-AER-%' order by p.id;

-- Ofertas de drones do protótipo.
insert into promocao (nome, escopo, data_inicio, data_fim, valor_desconto, ativa, dataCadastro) values
    ('Nimbus Mini 3 com R$ 500 off', 1, now() - interval '1 day', now() + interval '60 days', 500.00, true, now()),
    ('Sparrow Kids com R$ 200 off', 1, now() - interval '1 day', now() + interval '60 days', 200.00, true, now());
insert into promocao_produto (id_promocao, id_produto)
select pr.id, p.id from promocao pr join produto p on (pr.nome, p.sku) in (
    ('Nimbus Mini 3 com R$ 500 off', 'DRN-NM3-0038'),
    ('Sparrow Kids com R$ 200 off', 'DRN-SKD-0009'));

-- Fotos em midias-carga/ copiadas na subida por CargaMidias. A primeira de cada produto é a principal.
insert into midia_produto (id_produto, tipo, url, principal, ordem, alt_text, dataCadastro)
select p.id, 1, '/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d' || lpad((f.primeiro + o.ordem - 1)::text, 2, '0') || '.webp',
       o.ordem = 1, o.ordem, p.nome, now()
from produto p join (values
    ('DRN-AT10-0019', 7, 1), ('DRN-VFR-0027', 8, 1), ('DRN-SKD-0009', 9, 1),
    ('ACC-BFX2-0101', 10, 1), ('ACC-BNMP-0102', 11, 1), ('ACC-BAA-0103', 12, 1),
    ('ACC-HFX2-0201', 13, 1), ('ACC-HNM-0202', 14, 1),
    ('DRN-DJI-M4P', 24, 4), ('DRN-DJI-MA2', 29, 1), ('DRN-DJI-M2P', 31, 1),
    ('DRN-DJI-P3A', 32, 1), ('DRN-DJI-P3S', 33, 1), ('DRN-DJI-P2V', 34, 1),
    ('ACC-AER-BAT', 35, 3), ('ACC-AER-CTL', 38, 3), ('ACC-AER-HEL', 41, 3),
    ('ACC-AER-HUB', 44, 3), ('ACC-AER-MAL', 47, 3), ('ACC-AER-MOC', 50, 3),
    ('ACC-AER-FND', 53, 3), ('ACC-AER-FPV', 56, 3), ('ACC-AER-PRO', 59, 3), ('ACC-AER-BAS', 62, 3)
) as f(sku, primeiro, quantidade) on f.sku = p.sku
cross join lateral generate_series(1, f.quantidade) as o(ordem);

-- Selos técnicos dos cards (RTK, FPV, AGRO) vêm das tags do produto, como no protótipo (drones.html)
update produto set tags = coalesce(tags || ',', '') || 'rtk' where slug = 'heron-survey-pro';
update produto set tags = coalesce(tags || ',', '') || 'fpv' where slug = 'vortex-fpv-racer';
update produto set tags = coalesce(tags || ',', '') || 'agro' where slug = 'atlas-agro-10l';

-- Avaliações aprovadas de exemplo (protótipo produto.html): três pilotos de vitrine, sem login
insert into usuario (nome, email, keycloak_sub, ativo) values
    ('Renata Lima', 'renata.avaliacao@aeria.invalid', 'semente-avaliador-1', true),
    ('Marcos Souza', 'marcos.avaliacao@aeria.invalid', 'semente-avaliador-2', true),
    ('Juliana Prado', 'juliana.avaliacao@aeria.invalid', 'semente-avaliador-3', true);
insert into perfil_cliente (tipo_pessoa, nome, documento, telefone, usuario_id)
select 1, u.nome, d.doc, '63999990001', u.id from usuario u join (values
    ('renata.avaliacao@aeria.invalid', '11144477735'),
    ('marcos.avaliacao@aeria.invalid', '39053344705'),
    ('juliana.avaliacao@aeria.invalid', '12345678909')) d(email, doc) on d.email = u.email;
insert into avaliacao (status, nota, titulo, comentario, uso_principal, compraVerificada, id_produto, id_perfil_cliente, dataCadastro)
select 2, a.nota, a.titulo, a.comentario, a.uso, true, p.id, pc.id, now() - (a.dias || ' days')::interval
from (values
    ('falcon-x2-pro', 'renata.avaliacao@aeria.invalid', 5, 'Imagem impecável', 'Estável no vento e a câmera entrega muito detalhe. A bateria dura o que promete.', 'Fotografia', 12),
    ('falcon-x2-pro', 'marcos.avaliacao@aeria.invalid', 4, 'Ótimo para obras', 'Uso para acompanhar obras. Só senti falta de um case melhor na caixa.', 'Inspeção', 30),
    ('falcon-x2-standard', 'juliana.avaliacao@aeria.invalid', 5, 'Primeiro drone e acertei', 'Fácil de pilotar e o suporte me ajudou com o registro no SISANT.', 'Recreativo', 45),
    ('heron-survey-pro', 'marcos.avaliacao@aeria.invalid', 5, 'Precisão de verdade', 'O RTK fecha os levantamentos sem ponto de apoio. Valeu cada real.', 'Mapeamento', 20),
    ('atlas-agro-10l', 'renata.avaliacao@aeria.invalid', 4, 'Rende no talhão', 'Cobertura uniforme na pulverização. Recarga das baterias poderia ser mais rápida.', 'Agricultura', 60)
) a(slug, email, nota, titulo, comentario, uso, dias)
join produto p on p.slug = a.slug
join usuario u on u.email = a.email
join perfil_cliente pc on pc.usuario_id = u.id;
