-- Carga de dados da trilha A (identidade, compra, pagamento, pedido, estoque e devolucao). Ver docs/agentes/README.md.
-- Carregada depois de import.sql e import-b.sql (ordem: localidades, import, import-b, import-a).
-- Regras para as duas trilhas não colidirem:
--   * sem id fixo: deixe a sequence gerar;
--   * referência a outro registro por chave natural, com subconsulta
--     (ex.: (select id from produto where sku = 'DRN-FX2P')), nunca pelo número do id;
--   * só referencie dados do import.sql ou deste arquivo.

-- #19 Endereço principal do cliente semente (o mesmo dos pedidos da carga, que guardam a própria cópia: RN15).
insert into endereco_cliente (apelido, principal, cep, logradouro, numero, complemento, bairro, id_municipio, id_perfil_cliente, dataCadastro)
select 'Casa', true, '77001002', 'Quadra 104 Norte', '10', null, 'Plano Diretor Norte',
       (select id from municipio where codigo_ibge = 1721000),
       (select id from perfil_cliente where documento = '52998224725'), now();

-- #30 RegraFrete: retirada no showroom e fallback do agregador para EXPRESSA e PADRAO (ids do enum ModalidadeEntrega).
insert into regra_frete (modalidade, custo_fixo, prazo_dias, cep_origem, dataCadastro) values
  (1, 89.90, 3, '77001000', now()),
  (2, 39.90, 8, '77001000', now()),
  (3, 0.00, 1, '77001000', now());

-- Cliente de teste com e-mail que chega de verdade (D57): o Gmail entrega o "+cliente" na caixa da loja.
-- Login aeriadrones.ecommerce+cliente@gmail.com / aeria123, igual no realm do Keycloak (sub aeria-cliente-gmail).
insert into usuario (nome, email, keycloak_sub, ativo)
values ('Piloto Teste', 'aeriadrones.ecommerce+cliente@gmail.com', 'aeria-cliente-gmail', true);
insert into perfil_cliente (tipo_pessoa, nome, documento, telefone, usuario_id)
select 1, 'Piloto Teste', '11144477735', '63999991111', id from usuario where email = 'aeriadrones.ecommerce+cliente@gmail.com';
insert into endereco_cliente (apelido, principal, cep, logradouro, numero, complemento, bairro, id_municipio, id_perfil_cliente, dataCadastro)
select 'Casa', true, '77001002', 'Quadra 104 Norte', '12', null, 'Plano Diretor Norte',
       (select id from municipio where codigo_ibge = 1721000),
       (select id from perfil_cliente where documento = '11144477735'), now();
