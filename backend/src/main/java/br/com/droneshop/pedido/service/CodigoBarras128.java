package br.com.droneshop.pedido.service;

import java.io.IOException;

import org.apache.pdfbox.pdmodel.PDPageContentStream;

final class CodigoBarras128 {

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

    private static final int INICIO_B = 104;
    private static final int INICIO_C = 105;
    private static final int FIM = 106;

    private CodigoBarras128() {
    }

    static boolean aceitaB(String valor) {
        return valor.matches("[ -~]+");
    }

    static void desenharB(PDPageContentStream fluxo, float x, float y, float largura, float altura, String valor)
            throws IOException {
        if (!aceitaB(valor))
            throw new IllegalArgumentException("O conjunto B exige caracteres ASCII imprimíveis.");
        desenhar(fluxo, x, y, largura, altura, INICIO_B, valor.chars().map(c -> c - 32).toArray());
    }

    static void desenharC(PDPageContentStream fluxo, float x, float y, float largura, float altura, String valor)
            throws IOException {
        if (!valor.matches("(?:[0-9]{2})+"))
            throw new IllegalArgumentException("O conjunto C exige pares de dígitos.");
        int[] pares = new int[valor.length() / 2];
        for (int i = 0; i < pares.length; i++)
            pares[i] = Integer.parseInt(valor, 2 * i, 2 * i + 2, 10);
        desenhar(fluxo, x, y, largura, altura, INICIO_C, pares);
    }

    private static void desenhar(PDPageContentStream fluxo, float x, float y, float largura, float altura,
            int inicio, int[] dados) throws IOException {
        int modulos = (dados.length + 2) * 11 + 13;
        float modulo = largura / (modulos + 20);
        float posicao = simbolo(fluxo, x + (largura - modulos * modulo) / 2, y, altura, modulo, inicio);
        int soma = inicio;
        for (int i = 0; i < dados.length; i++) {
            soma += (i + 1) * dados[i];
            posicao = simbolo(fluxo, posicao, y, altura, modulo, dados[i]);
        }
        posicao = simbolo(fluxo, posicao, y, altura, modulo, soma % 103);
        simbolo(fluxo, posicao, y, altura, modulo, FIM);
        fluxo.fill();
    }

    private static float simbolo(PDPageContentStream fluxo, float x, float y, float altura, float modulo, int codigo)
            throws IOException {
        String padrao = PADROES_CODE_128[codigo];
        for (int i = 0; i < padrao.length(); i++) {
            float largura = (padrao.charAt(i) - '0') * modulo;
            if (i % 2 == 0)
                fluxo.addRect(x, y, largura, altura);
            x += largura;
        }
        return x;
    }
}
