package br.com.droneshop.testes;

import static br.com.droneshop.testes.Api.given;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.ValidatableResponse;

/**
 * Massa de dados dos testes das issues, montada só pela API (nunca pelo banco).
 * Desde a D40 cada versão é um produto: preço, estoque e embalagem vão no corpo do
 * drone/acessório (dadosComerciais) e o kit é o tipo KIT, em /kits.
 *
 * Os corpos seguem os contratos das issues (docs/issues/NNN.md). Cada método
 * cria registros novos com sufixo aleatório, então os testes não dependem uns
 * dos outros nem do total das tabelas. Ids de enum seguem D31 (ordem do diagrama).
 */
public final class Fixtures {

    // ids de enum (D31)
    public static final long PRODUTO_RASCUNHO = 1, PRODUTO_ATIVO = 2, PRODUTO_INATIVO = 3;
    public static final long TIPO_DRONE = 1, TIPO_ACESSORIO = 2, TIPO_KIT = 3;
    public static final long PAPEL_ADMIN = 1, PAPEL_OPERADOR = 2, PAPEL_CATALOGO = 3, PAPEL_ATENDIMENTO = 4,
            PAPEL_SOMENTE_LEITURA = 5;
    public static final long MOV_ENTRADA = 1, MOV_SAIDA = 2, MOV_AJUSTE = 3, MOV_DEVOLUCAO = 4, MOV_PERDA = 5;
    public static final long PF = 1, PJ = 2;
    public static final long PEDIDO_PENDENTE = 1, PEDIDO_PAGO = 2, PEDIDO_SEPARACAO = 3, PEDIDO_ENVIADO = 4,
            PEDIDO_ENTREGUE = 5, PEDIDO_EM_DEVOLUCAO = 6, PEDIDO_DEVOLVIDO = 7, PEDIDO_CANCELADO = 8;
    public static final long ENTREGA_EXPRESSA = 1, ENTREGA_PADRAO = 2, ENTREGA_RETIRADA = 3;
    public static final long PIX = 1, CARTAO = 2, BOLETO = 3, FATURAMENTO_PJ = 4;
    public static final long MODERACAO_PENDENTE = 1, MODERACAO_APROVADA = 2, MODERACAO_REJEITADA = 3;

    /** CEP de destino que o FreteFalso cota normalmente. */
    public static final String CEP_DESTINO = "77001002";

    private static Long idPalmas;

    private Fixtures() {
    }

    // ---------------------------------------------------------------- catálogo

    /**
     * Categoria e subcategoria são de drone; as "Acessorio" são a categoria e a subcategoria
     * de acessório da mesma árvore (a categoria pertence a um tipo, #8).
     */
    public record Arvore(long idMarca, String slugMarca, long idCategoria, String slugCategoria,
            long idSubcategoria, String slugSubcategoria, long idFornecedor,
            long idCategoriaAcessorio, long idSubcategoriaAcessorio) {
    }

    public record ProdutoCriado(long id, String slug, String sku) {
    }

    public static long idPalmas() {
        if (idPalmas == null)
            idPalmas = Dados.idMunicipio("TO", Dados.IBGE_PALMAS);
        return idPalmas;
    }

    /** Marca, categoria > subcategoria (uma de drone e uma de acessório) e fornecedor ativos. */
    public static Arvore arvore() {
        String s = Dados.sufixo();
        Map<String, Object> marca = new HashMap<>();
        marca.put("nome", "Marca " + s);
        marca.put("paisOrigem", "Brasil");
        marca.put("logoUrl", "https://cdn.exemplo.com.br/logo.png");
        marca.put("idStatus", Dados.ATIVA);
        marca.put("destacarHome", true);
        long idMarca = criar("/marcas", marca);

        long idCategoria = categoria("Categoria " + s, TIPO_DRONE);
        long idSub = subcategoria("Sub " + s, idCategoria);
        long idCategoriaAcessorio = categoria("Categoria acessorios " + s, TIPO_ACESSORIO);
        long idSubAcessorio = subcategoria("Sub acessorios " + s, idCategoriaAcessorio);

        Map<String, Object> endereco = new HashMap<>();
        endereco.put("cep", "77001002");
        endereco.put("logradouro", "Quadra 104 Norte");
        endereco.put("numero", "12");
        endereco.put("bairro", "Plano Diretor Norte");
        endereco.put("idMunicipio", idPalmas());
        Map<String, Object> forn = new HashMap<>();
        forn.put("razaoSocial", "Fornecedor " + s + " Ltda.");
        forn.put("cnpj", Dados.cnpjValido());
        forn.put("nomeContato", "Contato " + s);
        forn.put("emailContato", s + "@exemplo.com.br");
        forn.put("telefoneContato", "63999990000");
        forn.put("endereco", endereco);
        forn.put("idStatus", Dados.FORNECEDOR_ATIVO);
        long idForn = criar("/fornecedores", forn);

        return new Arvore(idMarca, "marca-" + s, idCategoria, "categoria-" + s, idSub, "sub-" + s, idForn,
                idCategoriaAcessorio, idSubAcessorio);
    }

    private static long categoria(String nome, long idTipo) {
        Map<String, Object> categoria = new HashMap<>();
        categoria.put("nome", nome);
        categoria.put("ordemExibicao", 1);
        categoria.put("idStatus", Dados.ATIVA);
        categoria.put("idTipo", idTipo);
        categoria.put("exibirMenu", true);
        return criar("/categorias", categoria);
    }

    private static long subcategoria(String nome, long idCategoria) {
        Map<String, Object> sub = new HashMap<>();
        sub.put("nome", nome);
        sub.put("idCategoria", idCategoria);
        sub.put("ordemExibicao", 1);
        sub.put("idStatus", Dados.ATIVA);
        return criar("/subcategorias", sub);
    }

    /** Preço, estoque e embalagem de um produto publicável (D40). Entra no corpo do drone/acessório. */
    public static Map<String, Object> dadosComerciais(String sku, double preco, int estoque) {
        Map<String, Object> v = new HashMap<>();
        v.put("sku", sku);
        v.put("preco", preco);
        v.put("custoAquisicao", BigDecimal.valueOf(preco).multiply(BigDecimal.valueOf(0.6)).doubleValue());
        v.put("estoqueFisico", estoque);
        v.put("estoqueMinimo", 1);
        v.put("pesoEmbalagemKg", 1.5);
        v.put("alturaEmbalagemCm", 20);
        v.put("larguraEmbalagemCm", 30);
        v.put("comprimentoEmbalagemCm", 25);
        return v;
    }

    /** Campos comuns de produto, ATIVO. */
    static Map<String, Object> produtoBase(String nome, Arvore a) {
        Map<String, Object> p = new HashMap<>();
        p.put("nome", nome);
        p.put("descricaoCurta", "Produto criado pelo teste.");
        p.put("descricao", "Descrição longa do produto criado pelo teste.");
        p.put("idMarca", a.idMarca());
        p.put("idSubcategoria", a.idSubcategoria());
        p.put("idFornecedor", a.idFornecedor());
        p.put("idStatus", PRODUTO_ATIVO);
        p.put("destaque", false);
        p.put("garantiaMeses", 12);
        p.put("dataLancamento", "2026-03-01");
        return p;
    }

    /** Corpo de drone ATIVO com todas as specs e o preço, estoque e embalagem informados. */
    public static Map<String, Object> drone(String nome, Arvore a, Map<String, Object> dadosComerciais) {
        Map<String, Object> d = produtoBase(nome, a);
        d.put("pesoGramas", 895);
        d.put("dimensoesDobrado", "22x10x9");
        d.put("dimensoesAberto", "35x29x11");
        d.put("autonomiaMinutos", 46);
        d.put("alcanceMetros", 15000);
        d.put("velocidadeMaximaKmh", 75);
        d.put("resolucaoFotoMp", 48);
        d.put("tipoSensor", "CMOS 1\"");
        d.put("resolucaoVideo", "5.1K");
        d.put("estabilizacao", "Gimbal 3 eixos");
        d.put("tipoBateria", "LiPo");
        d.put("capacidadeBateriaMah", 5000);
        d.put("tempoCarregamentoMinutos", 90);
        d.put("gpsIntegrado", true);
        d.put("sensoresAnticolisao", true);
        d.put("exigeRegistroAnac", true);
        d.put("classeAnac", "Classe 3");
        d.put("registroSisant", "");
        d.putAll(dadosComerciais);
        return d;
    }

    /** Corpo de acessório ATIVO, na subcategoria de acessório da árvore. */
    public static Map<String, Object> acessorio(String nome, Arvore a, Map<String, Object> dadosComerciais) {
        Map<String, Object> d = produtoBase(nome, a);
        d.put("idSubcategoria", a.idSubcategoriaAcessorio());
        d.put("tipoAcessorio", "Bateria");
        d.putAll(dadosComerciais);
        return d;
    }

    /** Item de "componentes" do kit. */
    public static Map<String, Object> componente(long idProduto, int quantidade) {
        Map<String, Object> c = new HashMap<>();
        c.put("idProduto", idProduto);
        c.put("quantidade", quantidade);
        return c;
    }

    /** Corpo de kit ATIVO (D7, D40): sem estoque nem embalagem, que vêm dos componentes. */
    public static Map<String, Object> kit(String nome, Arvore a, List<Map<String, Object>> componentes) {
        Map<String, Object> k = produtoBase(nome, a);
        k.put("sku", "KIT-" + Dados.sufixo().toUpperCase());
        k.put("preco", 9999.0);
        k.put("custoAquisicao", 6000.0);
        k.put("componentes", componentes);
        return k;
    }

    public static ProdutoCriado criarDrone(double preco, int estoque) {
        return criarDrone(arvore(), preco, estoque);
    }

    public static ProdutoCriado criarDrone(Arvore a, double preco, int estoque) {
        String s = Dados.sufixo();
        String sku = "DR-" + s.toUpperCase();
        return extrairProduto(given().contentType(ContentType.JSON)
                .body(drone("Drone " + s, a, dadosComerciais(sku, preco, estoque)))
                .when().post("/drones").then().statusCode(200).extract().jsonPath());
    }

    public static ProdutoCriado criarAcessorio(double preco, int estoque) {
        return criarAcessorio(arvore(), preco, estoque);
    }

    public static ProdutoCriado criarAcessorio(Arvore a, double preco, int estoque) {
        String s = Dados.sufixo();
        String sku = "AC-" + s.toUpperCase();
        return extrairProduto(given().contentType(ContentType.JSON)
                .body(acessorio("Acessorio " + s, a, dadosComerciais(sku, preco, estoque)))
                .when().post("/acessorios").then().statusCode(200).extract().jsonPath());
    }

    /** Kit ATIVO com os componentes informados (use componente(id, quantidade)). */
    @SafeVarargs
    public static ProdutoCriado criarKit(Map<String, Object>... componentes) {
        return extrairProduto(given().contentType(ContentType.JSON)
                .body(kit("Kit " + Dados.sufixo(), arvore(), lista(componentes)))
                .when().post("/kits").then().statusCode(200).extract().jsonPath());
    }

    private static ProdutoCriado extrairProduto(JsonPath j) {
        return new ProdutoCriado(j.getLong("id"), j.getString("slug"), j.getString("sku"));
    }

    /**
     * Corpo de PUT montado a partir do GET /produtos/{id}: o que é objeto na resposta
     * (marca, subcategoria, fornecedor, status, grupo, compatíveis, componentes) volta como id.
     * Campos só de leitura (margemPercentual, disponivel...) são ignorados pela API.
     */
    public static Map<String, Object> corpoDoProduto(long id) {
        JsonPath j = given().when().get("/produtos/{id}", id).then().statusCode(200).extract().jsonPath();
        Map<String, Object> p = new HashMap<>(j.getMap("$"));
        p.put("idMarca", j.get("marca.id"));
        p.put("idSubcategoria", j.get("subcategoria.id"));
        p.put("idFornecedor", j.get("fornecedor.id"));
        p.put("idStatus", j.get("status.id"));
        p.put("idGrupo", j.get("grupo.id"));
        if (j.get("compativeis") != null)
            p.put("idsCompativeis", j.getList("compativeis.id"));
        if (j.get("componentes") != null) {
            List<Map<String, Object>> componentes = new ArrayList<>();
            for (Map<String, Object> c : j.<Map<String, Object>>getList("componentes"))
                componentes.add(componente(((Number) c.get("idProduto")).longValue(), (Integer) c.get("quantidade")));
            p.put("componentes", componentes);
        }
        return p;
    }

    /** PUT na rota do tipo do produto (/drones, /acessorios ou /kits). */
    public static io.restassured.response.Response alterarProduto(long id, Map<String, Object> corpo) {
        @SuppressWarnings("unchecked")
        String tipo = ((Map<String, Object>) corpo.get("tipo")).get("nome").toString();
        String rota = switch (tipo) {
            case "DRONE" -> "/drones/{id}";
            case "ACESSORIO" -> "/acessorios/{id}";
            default -> "/kits/{id}";
        };
        return given().contentType(ContentType.JSON).body(corpo).when().put(rota, id);
    }

    // ---------------------------------------------------------------- pessoas

    public record Cliente(long id, String email, String senha, String token) {
    }

    /** CPF válido, só dígitos, diferente a cada chamada. */
    public static String cpfValido() {
        int[] n = new int[11];
        for (int i = 0; i < 9; i++)
            n[i] = ThreadLocalRandom.current().nextInt(10);
        n[9] = dvCpf(n, 9);
        n[10] = dvCpf(n, 10);
        StringBuilder sb = new StringBuilder();
        for (int d : n)
            sb.append(d);
        return sb.toString();
    }

    private static int dvCpf(int[] n, int tamanho) {
        int soma = 0;
        for (int i = 0; i < tamanho; i++)
            soma += n[i] * (tamanho + 1 - i);
        int r = (soma * 10) % 11;
        return r == 10 ? 0 : r;
    }

    /** Corpo de criação de conta PF (com os consentimentos que a #46 passa a exigir). */
    public static Map<String, Object> novaConta(String email) {
        Map<String, Object> c = new HashMap<>();
        c.put("nome", "Cliente " + email.substring(0, email.indexOf('@')));
        c.put("email", email);
        c.put("senha", "segredo123");
        c.put("idTipoPessoa", PF);
        c.put("documento", cpfValido());
        c.put("telefone", "63999990000");
        c.put("consentimentos", List.of(
                Map.of("tipo", "TERMOS_USO", "versao", "2026-10"),
                Map.of("tipo", "POLITICA_PRIVACIDADE", "versao", "2026-10")));
        return c;
    }

    /** Cria a conta pela rota pública e faz login. */
    public static Cliente novoCliente() {
        return novoCliente(true);
    }

    public static Cliente novoClienteSemDocumento() {
        return novoCliente(false);
    }

    private static Cliente novoCliente(boolean comDocumento) {
        String email = Dados.sufixo() + "@cliente.com.br";
        Map<String, Object> conta = novaConta(email);
        if (!comDocumento) {
            conta.remove("documento");
            conta.remove("idTipoPessoa");
        }
        long id = RestAssured.given().contentType(ContentType.JSON).body(conta)
                .when().post("/auth/cadastro").then().statusCode(200).extract().jsonPath().getLong("id");
        return new Cliente(id, email, "segredo123", Api.login(email, "segredo123"));
    }

    /** Endereço principal do cliente em Palmas; devolve o id. */
    public static long enderecoCliente(Cliente c) {
        return enderecoCliente(c, CEP_DESTINO, idPalmas(), null);
    }

    private static long enderecoCliente(Cliente c, String cep, long idMunicipio, String telefone) {
        Map<String, Object> e = new HashMap<>();
        e.put("apelido", "Casa");
        e.put("cep", cep);
        e.put("logradouro", "Quadra 104 Norte");
        e.put("numero", "10");
        e.put("complemento", "");
        e.put("bairro", "Plano Diretor Norte");
        e.put("idMunicipio", idMunicipio);
        e.put("principal", true);
        e.put("telefone", telefone);
        return Api.como(c.token()).contentType(ContentType.JSON).body(e)
                .when().post("/conta/enderecos").then().statusCode(200).extract().jsonPath().getLong("id");
    }

    /** Usuário administrativo com o papel informado; devolve o token. */
    public static String adminComPapel(long idPapel) {
        String email = Dados.sufixo() + "@aeria.com.br";
        Map<String, Object> u = new HashMap<>();
        u.put("nome", "Usuario " + email);
        u.put("email", email);
        u.put("senha", "provisoria123");
        u.put("idPapel", idPapel);
        u.put("ativo", true);
        given().contentType(ContentType.JSON).body(u).when().post("/admin/usuarios").then().statusCode(200);
        return Api.login(email, "provisoria123");
    }

    // ---------------------------------------------------------------- compra

    public static String novoCarrinho() {
        return RestAssured.given().when().post("/carrinho").then().statusCode(200)
                .extract().jsonPath().getString("token");
    }

    public static void adicionar(String tokenCarrinho, long idProduto, int quantidade) {
        Api.carrinho(tokenCarrinho).contentType(ContentType.JSON)
                .body(Map.of("idProduto", idProduto, "quantidade", quantidade))
                .when().post("/carrinho/itens").then().statusCode(200);
    }

    /**
     * Pedido PENDENTE do cliente: carrinho anônimo, vínculo, reserva e checkout
     * com entrega PADRAO e o método informado. Devolve o id do pedido.
     */
    public static long pedidoPendente(Cliente c, long idProduto, int quantidade, long idMetodo) {
        return pedidoPendente(c, idProduto, quantidade, idMetodo, null);
    }

    public static long pedidoPendente(Cliente c, long idProduto, int quantidade, long idMetodo, Integer parcelas) {
        return pedidoPendente(c, idProduto, quantidade, idMetodo, parcelas, ENTREGA_PADRAO);
    }

    private static long pedidoPendente(Cliente c, long idProduto, int quantidade, long idMetodo, Integer parcelas,
            long idModalidadeEntrega) {
        return pedidoPendente(c, idProduto, quantidade, idMetodo, parcelas, idModalidadeEntrega,
                CEP_DESTINO, idPalmas());
    }

    private static long pedidoPendente(Cliente c, long idProduto, int quantidade, long idMetodo, Integer parcelas,
            long idModalidadeEntrega, String cep, long idMunicipio) {
        return pedidoPendente(c, idProduto, quantidade, idMetodo, parcelas, idModalidadeEntrega, cep, idMunicipio,
                null, null);
    }

    public static long pedidoPendenteComTelefoneNoEndereco(Cliente cliente, long idProduto, String telefone) {
        return pedidoPendente(cliente, idProduto, 1, CARTAO, null, ENTREGA_PADRAO, CEP_DESTINO, idPalmas(),
                null, telefone);
    }

    private static long pedidoPendente(Cliente c, long idProduto, int quantidade, long idMetodo, Integer parcelas,
            long idModalidadeEntrega, String cep, long idMunicipio, String codigoCupom, String telefoneEndereco) {
        String carrinho = novoCarrinho();
        adicionar(carrinho, idProduto, quantidade);
        Api.carrinho(c.token(), carrinho).when().post("/carrinho/vincular").then().statusCode(200);
        if (codigoCupom != null)
            Api.carrinho(c.token(), carrinho).contentType(ContentType.JSON).body(Map.of("codigo", codigoCupom))
                    .when().post("/carrinho/cupom").then().statusCode(200);
        Api.carrinho(c.token(), carrinho).when().post("/carrinho/reservar").then().statusCode(200);
        long idEndereco = enderecoCliente(c, cep, idMunicipio, telefoneEndereco);
        String servico = Api.carrinho(c.token(), carrinho).contentType(ContentType.JSON)
                .body(Map.of("cep", cep)).when().post("/frete/cotacao")
                .then().statusCode(200).extract().jsonPath()
                .getString("find { it.modalidade.id == " + idModalidadeEntrega + " }.codigoServicoTransportadora");
        Map<String, Object> checkout = new HashMap<>();
        checkout.put("idEndereco", idEndereco);
        checkout.put("idModalidadeEntrega", idModalidadeEntrega);
        checkout.put("codigoServicoTransportadora", servico);
        checkout.put("idMetodoPagamento", idMetodo);
        if (parcelas != null)
            checkout.put("parcelas", parcelas);
        return Api.carrinho(c.token(), carrinho).contentType(ContentType.JSON).body(checkout)
                .when().post("/checkout").then().statusCode(200).extract().jsonPath().getLong("id");
    }

    /** Pedido PAGO: pendente + cartão aprovado no Asaas falso. */
    public static long pedidoPago(Cliente c, long idProduto, int quantidade) {
        return pedidoPago(c, idProduto, quantidade, ENTREGA_PADRAO);
    }

    public static long pedidoPago(Cliente c, long idProduto, int quantidade, long idModalidadeEntrega) {
        long id = pedidoPendente(c, idProduto, quantidade, CARTAO, null, idModalidadeEntrega);
        pagarComCartao(c, id).then().statusCode(200).body("status.nome", org.hamcrest.Matchers.equalTo("APROVADO"));
        return id;
    }

    public static long pedidoEnviado(Cliente c, long idModalidadeEntrega) {
        long pedido = pedidoPago(c, criarAcessorio(100.0, 5).id(), 1, idModalidadeEntrega);
        mudarStatus(pedido, PEDIDO_SEPARACAO).then().statusCode(204);
        mudarStatus(pedido, PEDIDO_ENVIADO).then().statusCode(204);
        return pedido;
    }

    public static long pedidoPagoComPix(Cliente cliente, long idProduto, String cep, long idMunicipio) {
        return pedidoPagoComPix(cliente, idProduto, cep, idMunicipio, null);
    }

    public static long pedidoPagoComPix(Cliente cliente, long idProduto, String cep, long idMunicipio, String codigoCupom) {
        long pedido = pedidoPendente(cliente, idProduto, 1, PIX, null, ENTREGA_PADRAO, cep, idMunicipio,
                codigoCupom, null);
        String transacao = Api.como(cliente.token()).contentType(ContentType.JSON).body(Map.of("metodo", "PIX"))
                .when().post("/pedidos/{id}/pagamentos/checkout", pedido)
                .then().statusCode(200).extract().path("idPagamentoGateway");
        Api.anonimo().when().post("/asaas-falso/sandbox/payment/{id}/confirm", transacao)
                .then().statusCode(200);
        Api.como(cliente.token()).contentType(ContentType.JSON).body(Map.of("idPagamentoGateway", transacao))
                .when().post("/pedidos/{id}/pagamentos/sincronizar", pedido)
                .then().statusCode(200).body("status.nome", org.hamcrest.Matchers.equalTo("APROVADO"));
        return pedido;
    }

    public static void informarCodigoRastreio(long idPedido, String codigo) {
        given().contentType(ContentType.JSON).body(Map.of("codigoRastreio", codigo))
                .when().put("/pedidos/{id}/entrega/codigo-rastreio", idPedido).then().statusCode(204);
    }

    public static long criarEventoRastreio(long idPedido, String descricao, String localizacao) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("descricao", descricao, "localizacao", localizacao))
                .when().post("/pedidos/{id}/rastreio", idPedido).then().statusCode(200)
                .extract().jsonPath().getLong("id");
    }

    public static io.restassured.response.Response pagarComCartao(Cliente c, long idPedido) {
        return Api.como(c.token()).contentType(ContentType.JSON).body(pagamentoComCartao("Cliente Teste"))
                .when().post("/pedidos/{id}/pagamentos/checkout", idPedido);
    }

    public static Map<String, Object> pagamentoComCartao(String nomeNoCartao) {
        return new HashMap<>(Map.of("metodo", "CARTAO_CREDITO", "parcelas", 1, "salvarCartao", false,
                "cartao", Map.of("titular", nomeNoCartao, "numero", "4242424242424242", "mesValidade", "12",
                        "anoValidade", "2035", "cvv", "123"),
                "titular", Map.of("cpf", cpfValido(), "cep", CEP_DESTINO, "numeroEndereco", "10",
                        "telefone", "63999990000")));
    }

    /** Leva um pedido PAGO até ENTREGUE pelo admin (use acessório, que não exige série). */
    public static void avancarAteEntregue(long idPedido) {
        for (long status : new long[] { PEDIDO_SEPARACAO, PEDIDO_ENVIADO, PEDIDO_ENTREGUE })
            mudarStatus(idPedido, status).then().statusCode(204);
    }

    public static io.restassured.response.Response mudarStatus(long idPedido, long idStatus) {
        return given().contentType(ContentType.JSON).body(Map.of("idStatus", idStatus))
                .when().patch("/pedidos/{id}/status", idPedido);
    }

    /** Id de um pedido da carga de dados no status informado (a #16 garante três por status). */
    public static long pedidoDaCarga(long idStatus) {
        // A listagem vem do mais novo para o mais antigo e os testes também criam pedidos:
        // o da carga é o mais antigo (a carga data os pedidos no passado).
        List<Long> ids = given().queryParam("idStatus", idStatus).queryParam("pageSize", 1000)
                .when().get("/pedidos").then().statusCode(200)
                .extract().jsonPath().getList("items.id", Long.class);
        return ids.get(ids.size() - 1);
    }

    public static ValidatableResponse cadastrarUnidade(long idProduto, String serie) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("idProduto", idProduto, "numeroSerie", serie, "registroAnac", ""))
                .when().post("/unidades").then();
    }

    // ---------------------------------------------------------------- apoio

    @SafeVarargs
    public static List<Map<String, Object>> lista(Map<String, Object>... itens) {
        return new ArrayList<>(List.of(itens));
    }

    public static long criar(String rota, Map<String, Object> corpo) {
        return given().contentType(ContentType.JSON).body(corpo)
                .when().post(rota).then().statusCode(200).extract().jsonPath().getLong("id");
    }
}
