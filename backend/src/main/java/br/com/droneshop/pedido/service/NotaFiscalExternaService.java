package br.com.droneshop.pedido.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import br.com.droneshop.endereco.model.Municipio;
import br.com.droneshop.endereco.repository.MunicipioRepository;
import br.com.droneshop.exception.ConflitoException;
import br.com.droneshop.exception.ServicoExternoIndisponivelException;
import br.com.droneshop.identidade.model.PerfilCliente;
import br.com.droneshop.pagamento.model.MetodoPagamento;
import br.com.droneshop.pedido.client.PlugNotasClient;
import br.com.droneshop.pedido.model.EnderecoPedido;
import br.com.droneshop.pedido.model.ItemPedido;
import br.com.droneshop.pedido.model.ModalidadeEntrega;
import br.com.droneshop.pedido.model.Pedido;
import br.com.droneshop.util.Textos;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

@ApplicationScoped
public class NotaFiscalExternaService {

    private static final Logger LOG = Logger.getLogger(NotaFiscalExternaService.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final BigDecimal CENTAVO = new BigDecimal("0.01");
    private static final List<String> TIPOS_LOGRADOURO = List.of("Alameda", "Avenida", "Chácara", "Colônia",
            "Condomínio", "Estância", "Estrada", "Fazenda", "Praça", "Prolongamento", "Rodovia", "Rua", "Sítio",
            "Travessa", "Vicinal", "Eqnp");

    @Inject
    @RestClient
    PlugNotasClient cliente;

    @Inject
    MunicipioRepository municipios;

    @ConfigProperty(name = "aeria.plugnotas.token")
    Optional<String> token;

    @ConfigProperty(name = "aeria.nfe.prefixo-integracao")
    String prefixoIntegracao;

    @ConfigProperty(name = "aeria.nfe.provedor")
    String provedor;

    @ConfigProperty(name = "aeria.nfe.emitente-cnpj")
    Optional<String> cnpjEmitente;

    @ConfigProperty(name = "aeria.nfe.emitente-uf")
    String ufEmitente;

    @ConfigProperty(name = "aeria.nfe.ncm")
    String ncm;

    boolean configurada() {
        return "plugnotas".equals(provedor) && token.filter(valor -> !valor.isBlank()).isPresent();
    }

    String emitir(Pedido pedido, long tentativa) {
        String idIntegracao = prefixoIntegracao + "-" + pedido.getId();
        if (tentativa > 1)
            idIntegracao += "-" + tentativa;
        Map<String, Object> corpo = corpo(pedido, idIntegracao);
        try {
            PlugNotasClient.Emissao resposta = cliente.emitir(List.of(corpo));
            if (resposta != null && resposta.documents() != null && !resposta.documents().isEmpty()) {
                PlugNotasClient.Documento documento = resposta.documents().getFirst();
                if (documento != null && Textos.nuloSeVazio(documento.id()) != null && documento.id().length() <= 50)
                    return documento.id();
            }
        } catch (WebApplicationException erro) {
            String existente = idDaNotaExistente(erro.getResponse());
            if (existente != null)
                return existente;
            LOG.warnf("PlugNotas recusou a nota do pedido %d (HTTP %d): %s", pedido.getId(),
                    erro.getResponse().getStatus(), corpoDoErro(erro.getResponse()));
            throw new ServicoExternoIndisponivelException("Falha ao emitir a nota fiscal no PlugNotas.", erro);
        } catch (ProcessingException erro) {
            throw new ServicoExternoIndisponivelException("Falha ao emitir a nota fiscal no PlugNotas.", erro);
        }
        throw new ServicoExternoIndisponivelException("O PlugNotas não retornou um ID válido para a nota fiscal.", null);
    }

    // 409 com o mesmo idIntegracao: a nota já foi aceita antes (nova tentativa depois de falha ao gravar); reaproveita o id
    private static String idDaNotaExistente(Response resposta) {
        if (resposta.getStatus() != 409)
            return null;
        try {
            JsonNode id = JSON.readTree(corpoDoErro(resposta)).path("error").path("data").path("current").path("id");
            return id.isTextual() && !id.asText().isBlank() && id.asText().length() <= 50 ? id.asText() : null;
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private static String corpoDoErro(Response resposta) {
        try {
            resposta.bufferEntity();
            return resposta.readEntity(String.class);
        } catch (RuntimeException e) {
            return "";
        }
    }

    private Map<String, Object> corpo(Pedido pedido, String idIntegracao) {
        String cnpj = cnpjEmitente.map(String::strip).filter(valor -> !valor.isEmpty())
                .orElseThrow(() -> new ConflitoException("Configure o CNPJ do emitente para emitir a nota fiscal."));
        EnderecoPedido endereco = pedido.getEnderecoEntrega();
        if (endereco == null || Textos.nuloSeVazio(endereco.getCidade()) == null
                || Textos.nuloSeVazio(endereco.getUf()) == null)
            throw new ConflitoException("O endereço do pedido não tem cidade e UF para localizar o código IBGE.");
        Municipio municipio = municipios.findByNomeAndSiglaEstado(endereco.getCidade(), endereco.getUf());
        if (municipio == null)
            throw new ConflitoException("Município do endereço do pedido não encontrado no cadastro do IBGE: "
                    + endereco.getCidade() + "/" + endereco.getUf() + ".");

        String cfop = ufEmitente.strip().equalsIgnoreCase(endereco.getUf().strip()) ? "5102" : "6102";
        boolean retirada = pedido.getEntrega() != null
                && pedido.getEntrega().getModalidade() == ModalidadeEntrega.RETIRADA_SHOWROOM;
        return Map.of("idIntegracao", idIntegracao, "natureza", "VENDA DE MERCADORIA",
                "presencial", "2", "consumidorFinal", true, "emitente", Map.of("cpfCnpj", cnpj),
                "destinatario", destinatario(pedido, endereco, municipio.getCodigoIbge()),
                "itens", itens(pedido, cfop), "pagamentos", List.of(pagamento(pedido)),
                "transporte", Map.of("modalidadeFrete", retirada ? "9" : "0"), "enviaremail", false);
    }

    private static Map<String, Object> destinatario(Pedido pedido, EnderecoPedido endereco, Integer codigoIbge) {
        PerfilCliente cliente = pedido.getCliente();
        String documento = pedido.documentoDestinatario();
        if (Textos.nuloSeVazio(documento) == null)
            throw new ConflitoException("O destinatário da nota fiscal precisa ter CPF ou CNPJ.");
        if (Textos.nuloSeVazio(endereco.getLogradouro()) == null)
            throw new ConflitoException("O endereço do destinatário da nota fiscal precisa ter logradouro.");
        String logradouro = endereco.getLogradouro().strip();
        String[] partes = logradouro.split("\\s+", 2);
        String prefixo = Textos.slug(partes[0]);
        String tipo = switch (prefixo) {
            case "av" -> "Avenida";
            case "r" -> "Rua";
            default -> TIPOS_LOGRADOURO.stream().filter(valor -> Textos.slug(valor).equals(prefixo))
                    .findFirst().orElse(null);
        };

        Map<String, Object> dadosEndereco = new LinkedHashMap<>();
        dadosEndereco.put("tipoLogradouro", tipo == null ? "Rua" : tipo);
        dadosEndereco.put("logradouro", tipo == null ? logradouro : logradouro.substring(partes[0].length()).strip());
        dadosEndereco.put("numero", endereco.getNumero());
        if (Textos.nuloSeVazio(endereco.getComplemento()) != null)
            dadosEndereco.put("complemento", endereco.getComplemento());
        dadosEndereco.put("bairro", endereco.getBairro());
        dadosEndereco.put("codigoCidade", codigoIbge.toString());
        dadosEndereco.put("descricaoCidade", endereco.getCidade());
        dadosEndereco.put("estado", endereco.getUf());
        dadosEndereco.put("cep", endereco.getCep());
        return Map.of("cpfCnpj", documento, "razaoSocial", cliente.getNome(),
                "email", cliente.getUsuario().getEmail(), "endereco", dadosEndereco);
    }

    private List<Map<String, Object>> itens(Pedido pedido, String cfop) {
        List<ItemPedido> itens = pedido.getItens();
        List<BigDecimal> valores = itens.stream().map(item -> item.getPrecoUnitarioCongelado()
                .multiply(BigDecimal.valueOf(item.getQuantidade()))).toList();
        BigDecimal totalProdutos = valores.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (totalProdutos.signum() <= 0)
            throw new ConflitoException("O pedido precisa ter itens com valor total positivo para emitir a nota fiscal.");
        BigDecimal descontoProdutos = pedido.getValorDesconto().min(totalProdutos);
        BigDecimal descontoFrete = pedido.getValorDesconto().subtract(descontoProdutos);
        BigDecimal freteLiquido = pedido.getValorFrete().subtract(descontoFrete).max(BigDecimal.ZERO);
        List<BigDecimal> fretes = ratear(freteLiquido, valores, totalProdutos);
        List<BigDecimal> descontos = ratear(descontoProdutos, valores, totalProdutos);
        List<Map<String, Object>> resultado = new ArrayList<>(itens.size());
        for (int i = 0; i < itens.size(); i++) {
            ItemPedido item = itens.get(i);
            var produto = item.getProduto();
            String ncmProduto = Textos.nuloSeVazio(produto.getNcm());
            BigDecimal preco = item.getPrecoUnitarioCongelado();
            resultado.add(Map.of("codigo", produto.getSku(), "descricao", produto.getNome(),
                    "ncm", ncmProduto == null ? ncm : ncmProduto, "cfop", cfop,
                    "quantidade", Map.of("comercial", item.getQuantidade(), "tributavel", item.getQuantidade()),
                    "valorUnitario", Map.of("comercial", preco, "tributavel", preco), "valor", valores.get(i),
                    "valorFrete", fretes.get(i), "valorDesconto", descontos.get(i),
                    "tributos", Map.of("icms", Map.of("origem", "0", "cst", "102"),
                            "pis", Map.of("cst", "08"), "cofins", Map.of("cst", "08"))));
        }
        return resultado;
    }

    private record Resto(int indice, BigDecimal numerador, BigDecimal valorItem) {
    }

    private static List<BigDecimal> ratear(BigDecimal total, List<BigDecimal> valores, BigDecimal totalProdutos) {
        List<BigDecimal> parcelas = new ArrayList<>(valores.size());
        List<Resto> restos = new ArrayList<>(valores.size());
        BigDecimal saldo = total;
        for (int i = 0; i < valores.size(); i++) {
            BigDecimal valor = valores.get(i);
            BigDecimal numerador = total.multiply(valor);
            BigDecimal parcela = numerador.divide(totalProdutos, 2, RoundingMode.DOWN);
            parcelas.add(parcela);
            saldo = saldo.subtract(parcela);
            restos.add(new Resto(i, numerador.subtract(parcela.multiply(totalProdutos)), valor));
        }
        restos.sort(Comparator.comparing(Resto::numerador).reversed()
                .thenComparing(Resto::valorItem, Comparator.reverseOrder()).thenComparingInt(Resto::indice));
        int centavosRestantes = saldo.movePointRight(2).intValueExact();
        for (int i = 0; i < centavosRestantes; i++) {
            int indice = restos.get(i).indice();
            parcelas.set(indice, parcelas.get(indice).add(CENTAVO));
        }
        return parcelas;
    }

    private static Map<String, Object> pagamento(Pedido pedido) {
        MetodoPagamento metodo = pedido.getMetodoPagamento();
        String meio = switch (metodo) {
            case PIX -> "17";
            case CARTAO -> "03";
            case BOLETO -> "15";
            case FATURAMENTO_PJ -> "99";
            case null -> "99";
        };
        Map<String, Object> pagamento = new LinkedHashMap<>();
        pagamento.put("aVista", true);
        pagamento.put("meio", meio);
        pagamento.put("valor", pedido.getValorTotal());
        if ("99".equals(meio))
            pagamento.put("descricaoMeio", metodo == null ? "Não informado" : "Faturamento PJ");
        return pagamento;
    }

    byte[] arquivo(String idExterno, boolean pdf) {
        if (!configurada())
            throw new ServicoExternoIndisponivelException("Configure o token do PlugNotas para baixar a nota fiscal.", null);
        try (Response resposta = pdf ? cliente.pdf(idExterno) : cliente.xml(idExterno)) {
            if (resposta.getStatus() == 202)
                throw new ConflitoException("Arquivo da nota ainda em geração. Tente de novo em instantes.");
            if (resposta.getStatus() == 200)
                return resposta.readEntity(byte[].class);
        } catch (ProcessingException | WebApplicationException erro) {
            throw new ServicoExternoIndisponivelException("Falha ao baixar o arquivo da nota fiscal no PlugNotas.", erro);
        }
        throw new ServicoExternoIndisponivelException("O PlugNotas não retornou o arquivo da nota fiscal.", null);
    }
}
