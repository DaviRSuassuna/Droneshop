package br.com.droneshop.pedido.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import br.com.droneshop.administracao.model.ConfiguracaoLoja;
import br.com.droneshop.catalogo.model.Produto;
import br.com.droneshop.pedido.client.RemetenteConfig;
import br.com.droneshop.pedido.model.Pedido;
import br.com.droneshop.util.Documentos;
import br.com.droneshop.util.Textos;

final class EtiquetaLocal {

    private static final float ALTURA = 425;
    private static final float LARGURA = 283;
    private static final float MARGEM = 10;
    private static final float LARGURA_QUADRO = LARGURA - 2 * MARGEM;
    private static final float RECUO = 17;
    private static final float LARGURA_TEXTO = LARGURA - 2 * RECUO;
    private static final Charset WIN_ANSI = Charset.forName("windows-1252");

    private final PDFont normal = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDFont negrito = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private final Pedido pedido;
    private final String numero;
    private final RemetenteConfig remetente;
    private final ConfiguracaoLoja configuracao;

    EtiquetaLocal(Pedido pedido, String numero, RemetenteConfig remetente, ConfiguracaoLoja configuracao) {
        this.pedido = pedido;
        this.numero = numero;
        this.remetente = remetente;
        this.configuracao = configuracao;
    }

    byte[] gerar() {
        var pdf = new ByteArrayOutputStream();
        try (var documento = new PDDocument()) {
            var pagina = new PDPage(new PDRectangle(LARGURA, ALTURA));
            documento.addPage(pagina);
            try (var fluxo = new PDPageContentStream(documento, pagina)) {
                fluxo.setLineWidth(0.6f);
                caixa(fluxo, 10, 170);
                cabecalho(fluxo);
                campo(fluxo, "Recebedor", RECUO, 155, LARGURA - RECUO);
                campo(fluxo, "Assinatura", RECUO, 169, 135);
                campo(fluxo, "Documento", 141, 169, LARGURA - RECUO);
                destinatario(fluxo);
                remetente(fluxo);
                texto(fluxo, "Etiqueta interna Aeria - sem postagem contratada", normal, 8,
                        RECUO, 408, LARGURA_TEXTO, true);
            }
            documento.save(pdf);
            return pdf.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível gerar a etiqueta local.", e);
        }
    }

    private void cabecalho(PDPageContentStream fluxo) throws IOException {
        var entrega = pedido.getEntrega();
        String transportadora = entrega == null ? null : entrega.getTransportadora();
        String rastreio = entrega == null ? null : Textos.nuloSeVazio(entrega.getCodigoRastreio());
        String codigo = rastreio != null && CodigoBarras128.aceitaB(rastreio) ? rastreio : numero;
        Map<Produto, Integer> itens = new LinkedHashMap<>();
        pedido.getItens().forEach(item -> itens.merge(item.getProduto(), item.getQuantidade(), Integer::sum));
        String peso = FreteServiceImpl.pacote(itens).weight().movePointRight(3).toPlainString();

        linha(fluxo, "AERIA DRONES", negrito, 14, 30);
        linha(fluxo, numero, negrito, 17, 50);
        texto(fluxo, transportadora, negrito, 11, RECUO, 67, 130, false);
        texto(fluxo, "Volume: 1/1", negrito, 9, 164, 62, 102, false);
        texto(fluxo, "Peso (g): " + peso, normal, 9, 164, 75, 102, false);
        CodigoBarras128.desenharB(fluxo, RECUO, ALTURA - 125, LARGURA_TEXTO, 43, codigo);
        texto(fluxo, juntar(" / ", codigo, codigo.equals(rastreio) ? null : rastreio), normal, 10,
                RECUO, 138, LARGURA_TEXTO, true);
    }

    private void destinatario(PDPageContentStream fluxo) throws IOException {
        var endereco = pedido.getEnderecoEntrega();
        caixa(fluxo, 186, 123);
        linha(fluxo, "DESTINATÁRIO", negrito, 11, 202);
        linha(fluxo, endereco.getDestinatario(), negrito, 11, 216);
        linha(fluxo, juntar(", ", endereco.getLogradouro(), endereco.getNumero()), normal, 10, 230);
        linha(fluxo, juntar(" - ", endereco.getComplemento(), endereco.getBairro()), normal, 10, 243);
        cepCidade(fluxo, endereco.getCep(), endereco.getCidade(), endereco.getUf(), 257);
        String cep = Documentos.somenteDigitos(endereco.getCep());
        if (cep != null && cep.length() == 8)
            CodigoBarras128.desenharC(fluxo, RECUO, ALTURA - 299, 145, 33, cep);
    }

    private void remetente(PDPageContentStream fluxo) throws IOException {
        caixa(fluxo, 315, 78);
        linha(fluxo, "REMETENTE", negrito, 11, 331);
        String nome = remetente.nome().map(Textos::nuloSeVazio).orElseGet(configuracao::getRemetentePadrao);
        linha(fluxo, juntar(" - ", nome, FormatoContato.fone(valor(remetente.telefone()))), normal, 10, 345);
        linha(fluxo, juntar(", ", valor(remetente.endereco()), valor(remetente.numero())), normal, 10, 358);
        linha(fluxo, juntar(" - ", valor(remetente.complemento()), valor(remetente.bairro())), normal, 10, 371);
        String cep = remetente.cep().map(Textos::nuloSeVazio).orElseGet(configuracao::getCepOrigemFrete);
        cepCidade(fluxo, cep, valor(remetente.cidade()), valor(remetente.uf()), 384);
    }

    private void cepCidade(PDPageContentStream fluxo, String cep, String cidade, String uf, float y) throws IOException {
        String cepVisivel = FormatoContato.cep(limpar(cep));
        linha(fluxo, cepVisivel, negrito, 10, y);
        float x = RECUO + (cepVisivel.isEmpty() ? 0 : negrito.getStringWidth(cepVisivel) / 100 + 5);
        texto(fluxo, juntar("/", cidade, uf), normal, 10, x, y, LARGURA - RECUO - x, false);
    }

    private void caixa(PDPageContentStream fluxo, float topo, float altura) throws IOException {
        fluxo.addRect(MARGEM, ALTURA - topo - altura, LARGURA_QUADRO, altura);
        fluxo.stroke();
    }

    private void campo(PDPageContentStream fluxo, String rotulo, float x, float y, float fim) throws IOException {
        String texto = rotulo + ":";
        texto(fluxo, texto, normal, 8, x, y, fim - x, false);
        fluxo.moveTo(x + normal.getStringWidth(texto) * 0.008f + 4, ALTURA - y);
        fluxo.lineTo(fim, ALTURA - y);
        fluxo.stroke();
    }

    private void linha(PDPageContentStream fluxo, String valor, PDFont fonte, float tamanho, float y) throws IOException {
        texto(fluxo, valor, fonte, tamanho, RECUO, y, LARGURA_TEXTO, false);
    }

    private void texto(PDPageContentStream fluxo, String valor, PDFont fonte, float tamanho, float x, float y,
            float largura, boolean centralizado) throws IOException {
        String visivel = limpar(valor);
        if (visivel.isEmpty())
            return;
        float larguraPorPonto = fonte.getStringWidth(visivel) / 1000;
        float fonteAjustada = Math.min(tamanho, largura / larguraPorPonto);
        if (centralizado)
            x += (largura - larguraPorPonto * fonteAjustada) / 2;
        fluxo.beginText();
        fluxo.setFont(fonte, fonteAjustada);
        fluxo.newLineAtOffset(x, ALTURA - y);
        fluxo.showText(visivel);
        fluxo.endText();
    }

    private static String limpar(String valor) {
        if (valor == null)
            return "";
        String normalizado = Normalizer.normalize(valor, Normalizer.Form.NFC)
                .replaceAll("[\\p{Cntrl}\\p{Z}]+", " ").replace('\u00ad', '-').strip();
        return new String(normalizado.getBytes(WIN_ANSI), WIN_ANSI);
    }

    private static String valor(Optional<String> campo) {
        return campo.orElse(null);
    }

    private static String juntar(String separador, String... campos) {
        return Stream.of(campos).map(Textos::nuloSeVazio).filter(Objects::nonNull).collect(Collectors.joining(separador));
    }
}
