package br.com.droneshop.pedido.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.text.Normalizer;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.util.Matrix;

import br.com.droneshop.pedido.client.RemetenteConfig;
import br.com.droneshop.pedido.mapper.PedidoResponseMapper;
import br.com.droneshop.pedido.model.EnderecoPedido;
import br.com.droneshop.pedido.model.ItemPedido;
import br.com.droneshop.pedido.model.NotaFiscal;
import br.com.droneshop.pedido.model.Pedido;
import br.com.droneshop.pedido.model.TipoOrigemNota;

final class Danfe {

    private static final Charset WIN_ANSI = Charset.forName("windows-1252");
    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter HORA_SAIDA = DateTimeFormatter.ofPattern("HH:mm");
    private static final String ZERO = "0,00";

    // Medidas em pontos, com origem no canto superior esquerdo.
    private static final float MARGEM = 24;
    private static final float LARGURA = PDRectangle.A4.getWidth() - 2 * MARGEM;
    private static final float ALTURA = PDRectangle.A4.getHeight();
    private static final float TITULO = 11;
    private static final float CAMPO = 20;
    private static final float ESPACO = 4;
    private static final float TOPO_CABECALHO = MARGEM + 55;
    private static final float ALTURA_CABECALHO = 70 + 3 * CAMPO;
    private static final float ALTURA_QUADROS = 5 * (TITULO + ESPACO) + 10 * CAMPO;
    private static final float ALTURA_COLUNAS = 18;
    private static final float ALTURA_ADICIONAIS = 78;
    private static final float FONTE_ITEM = 7;
    private static final float ENTRELINHA_ITEM = 8;
    private static final int[] COLUNAS = { 22, 7, 9, 8, 9, 13, 13, 19 };

    // Larguras alternadas de barras e espaços por símbolo Code 128 (ISO/IEC 15417).
    private static final String[] PADROES_CODE_128 = {
        "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212", "221213",
        "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221", "223211", "221132",
        "221231", "213212", "223112", "312131", "311222", "321122", "321221", "312212", "322112", "322211",
        "212123", "212321", "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
        "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121", "313121", "211331",
        "231131", "213113", "213311", "213131", "311123", "311321", "331121", "312113", "312311", "332111",
        "314111", "221411", "431111", "111224", "111422", "121124", "121421", "141122", "141221", "112214",
        "112412", "122114", "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
        "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
        "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311", "113141",
        "114131", "311141", "411131", "211412", "211214", "211232", "2331112"
    };
    private static final int INICIO_C = 105;
    private static final int FIM_CODE_128 = 106;

    private final PDFont normal = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDFont negrito = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private final NumberFormat moeda = NumberFormat.getNumberInstance(PT_BR);
    private final NotaFiscal nota;
    private final RemetenteConfig remetente;
    private final Pedido pedido;
    private final EnderecoPedido endereco;
    private final String cnpj;
    private final String destinatario;
    private final String numero;
    private final String cfop;
    private final boolean venda;

    Danfe(NotaFiscal nota, RemetenteConfig remetente, String cnpj, String ufEmitente, String destinatario) {
        this.nota = nota;
        this.remetente = remetente;
        this.cnpj = documento(cnpj);
        this.destinatario = destinatario;
        pedido = nota.getPedido();
        endereco = pedido.getEnderecoEntrega() == null ? new EnderecoPedido() : pedido.getEnderecoEntrega();
        venda = nota.getTipoOrigem() == TipoOrigemNota.VENDA;
        numero = nota.getNumero().matches("[0-9]{1,9}")
                ? String.format(Locale.ROOT, "%09d", Integer.parseInt(nota.getNumero()))
                        .replaceFirst("([0-9]{3})([0-9]{3})([0-9]{3})", "$1.$2.$3")
                : nota.getNumero();
        // Mesma regra da emissão no PlugNotas (NotaFiscalExternaService), para o CFOP bater com a nota.
        boolean mesmaUf = ufEmitente != null && ufEmitente.strip().equalsIgnoreCase(texto(endereco.getUf()).strip());
        cfop = venda ? (mesmaUf ? "5102" : "6102") : (mesmaUf ? "1202" : "2202");
        moeda.setMinimumFractionDigits(2);
        moeda.setMaximumFractionDigits(2);
    }

    byte[] gerar(Function<ItemPedido, String> ncm) {
        try (var pdf = new PDDocument(); var bytes = new ByteArrayOutputStream()) {
            var itens = new ArrayList<LinhaItem>();
            for (ItemPedido item : pedido.getItens()) {
                List<String> descricao = quebrar(item.getProduto().getNome(), LARGURA * COLUNAS[0] / 100 - 8);
                descricao.add("[NCM " + ncm.apply(item) + "]");
                itens.add(new LinhaItem(item, descricao));
            }
            var paginas = paginar(itens);
            for (int i = 0; i < paginas.size(); i++) {
                var folha = new PDPage(PDRectangle.A4);
                pdf.addPage(folha);
                try (var fluxo = new PDPageContentStream(pdf, folha)) {
                    var pagina = new Pagina(fluxo);
                    pagina.marcaDagua();
                    if (i == 0) {
                        canhoto(pagina);
                    }
                    cabecalho(pagina, i + 1, paginas.size());
                    if (i == 0) {
                        quadros(pagina);
                    }
                    float fim = produtos(pagina, topoProdutos(i == 0), paginas.get(i));
                    if (i == paginas.size() - 1) {
                        adicionais(pagina, fim + ESPACO);
                    }
                }
            }
            pdf.save(bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível gerar o DANFE simulado.", e);
        }
    }

    private static float topoProdutos(boolean primeira) {
        return (primeira ? TOPO_CABECALHO + ALTURA_QUADROS : MARGEM) + ALTURA_CABECALHO + ESPACO;
    }

    private static List<List<LinhaItem>> paginar(List<LinhaItem> itens) {
        var paginas = new ArrayList<List<LinhaItem>>();
        var pagina = new ArrayList<LinhaItem>();
        paginas.add(pagina);
        float y = topoProdutos(true) + TITULO + ALTURA_COLUNAS;
        float limite = ALTURA - MARGEM - ALTURA_ADICIONAIS - ESPACO;
        for (LinhaItem item : itens) {
            if (y + item.altura() > limite) {
                pagina = new ArrayList<>();
                paginas.add(pagina);
                y = topoProdutos(false) + TITULO + ALTURA_COLUNAS;
            }
            pagina.add(item);
            y += item.altura();
        }
        return paginas;
    }

    private void canhoto(Pagina p) throws IOException {
        float recibo = LARGURA * 0.83f;
        float data = recibo * 0.3f;
        float topo = MARGEM;
        p.campo(MARGEM, topo, recibo, 23, "RECEBEMOS DE " + remetente.nome().orElse("")
                + " OS PRODUTOS/SERVIÇOS CONSTANTES DA NOTA FISCAL ELETRÔNICA INDICADA AO LADO", "", false);
        p.campo(MARGEM, topo + 23, data, 22, "DATA DE RECEBIMENTO", "", false);
        p.campo(MARGEM + data, topo + 23, recibo - data, 22, "IDENTIFICAÇÃO E ASSINATURA DO RECEBEDOR", "", false);
        float x = MARGEM + recibo;
        float largura = LARGURA - recibo;
        p.caixa(x, topo, largura, 45);
        p.centralizar(x, topo + 13, largura, "NF-e", negrito, 10);
        p.centralizar(x, topo + 26, largura, "Nº " + numero, normal, 8);
        p.centralizar(x, topo + 37, largura, "SÉRIE " + nota.getSerie(), normal, 7);
        p.corte(topo + 50);
    }

    private void cabecalho(Pagina p, int folha, int total) throws IOException {
        float y = folha == 1 ? TOPO_CABECALHO : MARGEM;
        float larguraEmitente = LARGURA * 0.31f;
        float larguraDanfe = LARGURA * 0.23f;
        float larguraChave = LARGURA - larguraEmitente - larguraDanfe;
        float xDanfe = MARGEM + larguraEmitente;
        float xChave = xDanfe + larguraDanfe;
        p.caixa(MARGEM, y, larguraEmitente, 70);
        p.centralizar(MARGEM, y + 16, larguraEmitente, remetente.nome().orElse(""), negrito, 11);
        p.centralizar(MARGEM, y + 28, larguraEmitente,
                juntar(", ", remetente.endereco().orElse(""), remetente.numero().orElse("")), normal, 8);
        p.centralizar(MARGEM, y + 38, larguraEmitente,
                juntar(" - ", remetente.complemento().orElse(""), remetente.bairro().orElse("")), normal, 8);
        p.centralizar(MARGEM, y + 48, larguraEmitente,
                juntar(" - ", juntar("/", remetente.cidade().orElse(""), remetente.uf().orElse("")),
                        cep(remetente.cep().orElse(""))), normal, 8);
        p.centralizar(MARGEM, y + 58, larguraEmitente, fone(remetente.telefone().orElse("")), normal, 8);

        p.caixa(xDanfe, y, larguraDanfe, 70);
        p.centralizar(xDanfe, y + 11, larguraDanfe, "DANFE", negrito, 11);
        p.centralizar(xDanfe, y + 20, larguraDanfe, "DOCUMENTO AUXILIAR DA NOTA FISCAL ELETRÔNICA", normal, 5);
        float xTipo = xDanfe + (larguraDanfe - 16) / 2;
        p.caixa(xTipo, y + 24, 16, 15);
        p.centralizar(xTipo, y + 35, 16, venda ? "1" : "0", negrito, 9);
        p.centralizar(xDanfe, y + 48, larguraDanfe, "0 - ENTRADA  1 - SAÍDA", normal, 6);
        p.centralizar(xDanfe, y + 57, larguraDanfe, "Nº " + numero, negrito, 8);
        p.centralizar(xDanfe, y + 66, larguraDanfe, "SÉRIE " + nota.getSerie() + "    FOLHA " + folha + "/" + total,
                normal, 7);

        p.caixa(xChave, y, larguraChave, 25);
        String chave = texto(nota.getChaveAcesso());
        p.codigoBarras(xChave, y + 2, larguraChave, chave);
        p.caixa(xChave, y + 25, larguraChave, 25);
        p.escrever(xChave + 4, y + 32, "CHAVE DE ACESSO", normal, 5.5f);
        p.centralizar(xChave, y + 44, larguraChave, chave.replaceAll("([0-9]{4})(?=[0-9])", "$1 "), negrito, 8);
        p.caixa(xChave, y + 50, larguraChave, 20);
        p.centralizar(xChave, y + 58, larguraChave, "Consulte a autenticidade no portal nacional da NF-e", normal, 6);
        p.centralizar(xChave, y + 66, larguraChave, "www.nfe.fazenda.gov.br/portal ou no site da SEFAZ autorizadora",
                normal, 6);

        var emissao = nota.getDataEmissao();
        p.linha(y + 70, new int[] { 54, 46 },
                campo("NATUREZA DA OPERAÇÃO", venda ? "VENDA DE MERCADORIA" : "DEVOLUÇÃO DE MERCADORIA"),
                campo("PROTOCOLO DE AUTORIZAÇÃO DE USO",
                        "Ambiente de homologação " + DATA.format(emissao) + " " + HORA.format(emissao)));
        p.linha(y + 70 + CAMPO, new int[] { 31, 36, 33 },
                campo("INSCRIÇÃO ESTADUAL", "ISENTO"), campo("INSCRIÇÃO ESTADUAL DO SUBSTITUTO TRIBUTÁRIO", ""),
                campo("CNPJ / CPF", cnpj));
        p.linha(y + 70 + 2 * CAMPO, new int[] { 100 }, campo("CÓDIGO DO REGIME TRIBUTÁRIO", "1 - SIMPLES NACIONAL"));
    }

    private void quadros(Pagina p) throws IOException {
        var emissao = nota.getDataEmissao();
        String data = DATA.format(emissao);
        float y = TOPO_CABECALHO + ALTURA_CABECALHO + ESPACO;
        y = p.titulo(y, "DESTINATÁRIO / REMETENTE");
        y = p.linha(y, new int[] { 56, 26, 18 }, campo("NOME / RAZÃO SOCIAL", destinatario),
                campo("CNPJ / CPF", documento(pedido.documentoDestinatario())), campo("DATA DE EMISSÃO", data));
        y = p.linha(y, new int[] { 46, 24, 12, 18 },
                campo("ENDEREÇO", juntar(", ", endereco.getLogradouro(), endereco.getNumero(), endereco.getComplemento())),
                campo("BAIRRO / DISTRITO", endereco.getBairro()), campo("CEP", cep(endereco.getCep())),
                campo("DATA DE ENTRADA / SAÍDA", data));
        y = p.linha(y, new int[] { 30, 18, 8, 26, 18 },
                campo("MUNICÍPIO", endereco.getCidade()), campo("FONE / FAX", fone(endereco.getTelefone())),
                campo("UF", endereco.getUf()), campo("INSCRIÇÃO ESTADUAL", "ISENTO"),
                campo("HORA DE SAÍDA", HORA_SAIDA.format(emissao)));

        y = p.titulo(y + ESPACO, "TOTAL DOS PRODUTOS E TOTAL DA NOTA");
        y = p.linha(y, new int[] { 22, 20, 20, 18, 20 },
                monetario("VALOR TOTAL DOS PRODUTOS", moeda.format(pedido.getValorProdutos())),
                monetario("VALOR DO FRETE", moeda.format(pedido.getValorFrete())), monetario("VALOR DO SEGURO", ZERO),
                monetario("DESCONTO", moeda.format(pedido.getValorDesconto())), monetario("OUTRAS DESPESAS", ZERO));
        y = p.linha(y, new int[] { 100 }, monetario("VALOR TOTAL DA NOTA", moeda.format(pedido.getValorTotal())));

        y = p.titulo(y + ESPACO, "TOTAL DO ICMS / IPI");
        y = p.linha(y, new int[] { 22, 20, 20, 18, 20 },
                monetario("BASE DE CÁLCULO DO ICMS", ZERO), monetario("VALOR DO ICMS", ZERO),
                monetario("BASE DE CÁLCULO DO ICMS ST", ZERO), monetario("VALOR DO ICMS ST", ZERO),
                monetario("VALOR DO IPI", ZERO));
        y = p.titulo(y + ESPACO, "TOTAL DO IBS / CBS / IS");
        y = p.linha(y, new int[] { 27, 24, 25, 24 }, monetario("VALOR DA CBS", ZERO), monetario("VALOR DO IBS UF", ZERO),
                monetario("VALOR DO IBS MUNICÍPIO", ZERO), monetario("VALOR DO IMPOSTO SELETIVO", ZERO));

        y = p.titulo(y + ESPACO, "TRANSPORTADOR / VOLUMES TRANSPORTADOS");
        String transportadora = pedido.getEntrega() == null ? "" : pedido.getEntrega().getTransportadora();
        y = p.linha(y, new int[] { 30, 14, 14, 14, 8, 20 }, campo("RAZÃO SOCIAL", transportadora),
                campo("FRETE POR CONTA", "0 - Remetente"), campo("CÓDIGO ANTT", ""), campo("PLACA DO VEÍCULO", ""),
                campo("UF", ""), campo("CNPJ / CPF", ""));
        y = p.linha(y, new int[] { 40, 24, 8, 28 },
                campo("ENDEREÇO", ""), campo("MUNICÍPIO", ""), campo("UF", ""), campo("INSCRIÇÃO ESTADUAL", ""));
        p.linha(y, new int[] { 16, 20, 16, 18, 15, 15 }, campo("QUANTIDADE", "1"), campo("ESPÉCIE", "Volume"),
                campo("MARCA", ""), campo("NUMERAÇÃO", ""), campo("PESO BRUTO", ""), campo("PESO LÍQUIDO", ""));
    }

    private float produtos(Pagina p, float y, List<LinhaItem> itens) throws IOException {
        y = p.titulo(y, "DADOS DOS PRODUTOS / SERVIÇOS");
        String[] rotulos = { "DESCRIÇÃO DO PRODUTO / SERVIÇO", "CST / CFOP", "QTD / UN", "VLR UNIT", "VLR TOTAL",
                "BASES DE CÁLCULO", "ALÍQUOTAS", "VALOR DOS TRIBUTOS" };
        float[] bordas = new float[COLUNAS.length + 1];
        bordas[0] = MARGEM;
        for (int i = 0; i < COLUNAS.length; i++) {
            float largura = LARGURA * COLUNAS[i] / 100;
            p.caixa(bordas[i], y, largura, ALTURA_COLUNAS);
            p.centralizar(bordas[i], y + 11, largura, rotulos[i], negrito, 5.5f);
            bordas[i + 1] = bordas[i] + largura;
        }
        y += ALTURA_COLUNAS;
        for (LinhaItem linha : itens) {
            float altura = linha.altura();
            for (int i = 0; i < COLUNAS.length; i++) {
                p.caixa(bordas[i], y, bordas[i + 1] - bordas[i], altura);
            }
            for (int i = 0; i < linha.descricao().size(); i++) {
                p.escrever(bordas[0] + 4, y + 9 + i * ENTRELINHA_ITEM, linha.descricao().get(i), normal, FONTE_ITEM);
            }
            ItemPedido item = linha.item();
            p.ajustado(bordas[1], y + 9, bordas[2] - bordas[1], "CST 102", normal, FONTE_ITEM, false);
            p.ajustado(bordas[1], y + 17, bordas[2] - bordas[1], "CFOP " + cfop, normal, FONTE_ITEM, false);
            p.ajustado(bordas[2], y + 9, bordas[3] - bordas[2], String.format(PT_BR, "%,d", item.getQuantidade()),
                    normal, FONTE_ITEM, true);
            p.direita(bordas[3] - 4, y + 17, "UN", normal, FONTE_ITEM);
            p.ajustado(bordas[3], y + 9, bordas[4] - bordas[3], moeda.format(item.getPrecoUnitarioCongelado()),
                    normal, FONTE_ITEM, true);
            BigDecimal total = item.getPrecoUnitarioCongelado().multiply(BigDecimal.valueOf(item.getQuantidade()));
            p.ajustado(bordas[4], y + 9, bordas[5] - bordas[4], moeda.format(total), normal, FONTE_ITEM, true);
            p.tributos(bordas[5], bordas[6], y, ZERO, "ICMS", "IBS / CBS", "IS", "IPI");
            p.tributos(bordas[6], bordas[7], y, "0,00% / 0,00%", "ICMS / CBS", "IBS UF / IPI", "IBS MUN / IS");
            p.tributos(bordas[7], bordas[8], y, "0,00 / 0,00", "ICMS / CBS", "IBS UF / IPI", "IBS MUN / IS");
            y += altura;
        }
        return y;
    }

    private void adicionais(Pagina p, float y) throws IOException {
        y = p.titulo(y, "DADOS ADICIONAIS");
        float largura = LARGURA * 0.66f;
        p.campo(MARGEM, y, largura, ALTURA_ADICIONAIS - TITULO, "INFORMAÇÕES COMPLEMENTARES", "", false);
        p.campo(MARGEM + largura, y, LARGURA - largura, ALTURA_ADICIONAIS - TITULO, "RESERVADO AO FISCO", "", false);
        p.escrever(MARGEM + 4, y + 17, "NF-e simulada em ambiente de homologação - sem valor fiscal.", normal, 7);
        p.escrever(MARGEM + 4, y + 27, "Pedido " + PedidoResponseMapper.numero(pedido.getId()), normal, 7);
        p.escrever(MARGEM + 4, y + 37, "Documento emitido por ME ou EPP optante pelo Simples Nacional.", normal, 7);
        if (pedido.getValorDesconto().signum() > 0) {
            String origens = pedido.getDescontos().stream().map(desconto -> switch (desconto.getOrigem()) {
                case CUPOM -> "cupom";
                case PROMOCAO -> "promoção";
                case PIX -> "Pix";
            }).distinct().collect(Collectors.joining(", "));
            p.escrever(MARGEM + 4, y + 47, "Desconto aplicado: " + origens, normal, 7);
        }
    }

    private List<String> quebrar(String valor, float limite) throws IOException {
        var linhas = new ArrayList<String>();
        String restante = texto(valor);
        while (medir(restante, normal, FONTE_ITEM) > limite) {
            int fim = restante.length() - 1;
            while (medir(restante.substring(0, fim), normal, FONTE_ITEM) > limite) {
                fim--;
            }
            int espaco = restante.lastIndexOf(' ', fim);
            if (espaco > 0) {
                fim = espaco;
            }
            linhas.add(restante.substring(0, fim));
            restante = restante.substring(fim).stripLeading();
        }
        linhas.add(restante);
        return linhas;
    }

    private static String texto(String valor) {
        if (valor == null) {
            return "";
        }
        String normalizado = Normalizer.normalize(valor, Normalizer.Form.NFC)
                .replaceAll("[\\p{Cntrl}\\p{Z}]+", " ").replace('\u00ad', '-').strip();
        return new String(normalizado.getBytes(WIN_ANSI), WIN_ANSI);
    }

    private static String juntar(String separador, String... valores) {
        return Arrays.stream(valores).map(Danfe::texto).filter(valor -> !valor.isEmpty())
                .collect(Collectors.joining(separador));
    }

    private static String documento(String valor) {
        String digitos = texto(valor).replaceAll("[./-]", "");
        return switch (digitos.length()) {
            case 11 -> digitos.replaceFirst("([0-9]{3})([0-9]{3})([0-9]{3})([0-9]{2})", "$1.$2.$3-$4");
            case 14 -> digitos.replaceFirst("([0-9]{2})([0-9]{3})([0-9]{3})([0-9]{4})([0-9]{2})", "$1.$2.$3/$4-$5");
            default -> texto(valor);
        };
    }

    private static String cep(String valor) {
        return texto(valor).replaceFirst("^([0-9]{5})([0-9]{3})$", "$1-$2");
    }

    private static String fone(String valor) {
        return texto(valor).replaceFirst("^([0-9]{2})([0-9]{4,5})([0-9]{4})$", "($1) $2-$3");
    }

    private static float medir(String valor, PDFont fonte, float tamanho) throws IOException {
        return fonte.getStringWidth(valor) * tamanho / 1000;
    }

    private static Campo campo(String rotulo, String valor) {
        return new Campo(rotulo, valor, false);
    }

    private static Campo monetario(String rotulo, String valor) {
        return new Campo(rotulo, valor, true);
    }

    private record Campo(String rotulo, String valor, boolean direita) {}

    private record LinhaItem(ItemPedido item, List<String> descricao) {
        float altura() {
            return Math.max(35, 4 + descricao.size() * ENTRELINHA_ITEM);
        }
    }

    private final class Pagina {
        private final PDPageContentStream fluxo;

        Pagina(PDPageContentStream fluxo) throws IOException {
            this.fluxo = fluxo;
            fluxo.setLineWidth(0.4f);
            fluxo.setStrokingColor(0.42f);
        }

        void marcaDagua() throws IOException {
            String marca = "SEM VALOR FISCAL";
            float tamanho = 48;
            float angulo = (float) Math.toRadians(35);
            float meiaLargura = medir(marca, negrito, tamanho) / 2;
            fluxo.setNonStrokingColor(0.91f);
            fluxo.beginText();
            fluxo.setFont(negrito, tamanho);
            fluxo.setTextMatrix(Matrix.getRotateInstance(angulo,
                    (float) (PDRectangle.A4.getWidth() / 2 - meiaLargura * Math.cos(angulo)),
                    (float) (ALTURA / 2 - meiaLargura * Math.sin(angulo))));
            fluxo.showText(marca);
            fluxo.endText();
            fluxo.setNonStrokingColor(0f);
        }

        void corte(float y) throws IOException {
            fluxo.setLineDashPattern(new float[] { 3, 2 }, 0);
            fluxo.moveTo(MARGEM, ALTURA - y);
            fluxo.lineTo(MARGEM + LARGURA, ALTURA - y);
            fluxo.stroke();
            fluxo.setLineDashPattern(new float[0], 0);
        }

        void caixa(float x, float y, float largura, float altura) throws IOException {
            retangulo(x, y, largura, altura);
            fluxo.stroke();
        }

        private void retangulo(float x, float y, float largura, float altura) throws IOException {
            fluxo.addRect(x, ALTURA - y - altura, largura, altura);
        }

        float titulo(float y, String rotulo) throws IOException {
            fluxo.setNonStrokingColor(0.94f);
            retangulo(MARGEM, y, LARGURA, TITULO);
            fluxo.fillAndStroke();
            fluxo.setNonStrokingColor(0f);
            escrever(MARGEM + 4, y + 8, rotulo, negrito, 7);
            return y + TITULO;
        }

        float linha(float y, int[] larguras, Campo... campos) throws IOException {
            float x = MARGEM;
            for (int i = 0; i < campos.length; i++) {
                float largura = LARGURA * larguras[i] / 100;
                Campo campo = campos[i];
                campo(x, y, largura, CAMPO, campo.rotulo(), campo.valor(), campo.direita());
                x += largura;
            }
            return y + CAMPO;
        }

        void campo(float x, float y, float largura, float altura, String rotulo, String valor, boolean direita)
                throws IOException {
            caixa(x, y, largura, altura);
            ajustado(x, y + 7, largura, rotulo, normal, 5.5f, false);
            ajustado(x, y + 16, largura, valor, normal, 8, direita);
        }

        void tributos(float x, float fim, float y, String valor, String... rotulos) throws IOException {
            for (int i = 0; i < rotulos.length; i++) {
                float linha = y + 8 + i * 7;
                escrever(x + 3, linha, rotulos[i], normal, 4.6f);
                direita(fim - 3, linha, valor, normal, 4.6f);
            }
        }

        private void ajustado(float x, float y, float largura, String valor, PDFont fonte, float tamanho,
                boolean direita) throws IOException {
            String texto = texto(valor);
            float larguraTexto = medir(texto, fonte, tamanho);
            float disponivel = largura - 8;
            if (larguraTexto > disponivel) {
                tamanho *= disponivel / larguraTexto;
                larguraTexto = disponivel;
            }
            escrever(direita ? x + largura - 4 - larguraTexto : x + 4, y, texto, fonte, tamanho);
        }

        void centralizar(float x, float y, float largura, String valor, PDFont fonte, float tamanho) throws IOException {
            String texto = texto(valor);
            float larguraTexto = medir(texto, fonte, tamanho);
            float disponivel = largura - 8;
            if (larguraTexto > disponivel) {
                tamanho *= disponivel / larguraTexto;
                larguraTexto = disponivel;
            }
            escrever(x + (largura - larguraTexto) / 2, y, texto, fonte, tamanho);
        }

        void direita(float x, float y, String valor, PDFont fonte, float tamanho) throws IOException {
            escrever(x - medir(valor, fonte, tamanho), y, valor, fonte, tamanho);
        }

        void escrever(float x, float y, String valor, PDFont fonte, float tamanho) throws IOException {
            if (valor.isEmpty()) {
                return;
            }
            fluxo.beginText();
            fluxo.setFont(fonte, tamanho);
            fluxo.newLineAtOffset(x, ALTURA - y);
            fluxo.showText(valor);
            fluxo.endText();
        }

        void codigoBarras(float x, float y, float largura, String chave) throws IOException {
            if (!chave.matches("[0-9]{44}")) {
                return;
            }
            int pares = chave.length() / 2;
            int modulos = (pares + 2) * 11 + 13; // início, pares, verificador e fim
            float modulo = (largura - 32) / (modulos + 20); // margem livre de dez módulos de cada lado
            float inicio = x + (largura - modulos * modulo) / 2;
            float posicao = simbolo(inicio, y, modulo, INICIO_C);
            int soma = INICIO_C;
            for (int i = 0; i < pares; i++) {
                int par = Integer.parseInt(chave, 2 * i, 2 * i + 2, 10);
                soma += (i + 1) * par;
                posicao = simbolo(posicao, y, modulo, par);
            }
            posicao = simbolo(posicao, y, modulo, soma % 103);
            simbolo(posicao, y, modulo, FIM_CODE_128);
            fluxo.fill();
        }

        private float simbolo(float x, float y, float modulo, int codigo) throws IOException {
            String padrao = PADROES_CODE_128[codigo];
            for (int i = 0; i < padrao.length(); i++) {
                float largura = (padrao.charAt(i) - '0') * modulo;
                if (i % 2 == 0) {
                    retangulo(x, y, largura, 21);
                }
                x += largura;
            }
            return x;
        }
    }
}
