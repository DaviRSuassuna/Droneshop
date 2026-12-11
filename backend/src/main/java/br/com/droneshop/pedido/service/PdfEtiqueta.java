package br.com.droneshop.pedido.service;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** PDF de texto em A5, com fonte padrão WinAnsi; não depende de serviço externo. */
final class PdfEtiqueta {
    private static final Charset CODIFICACAO = Charset.forName("windows-1252");
    private static final int CARACTERES_POR_LINHA = 52;
    private static final int LINHAS_POR_PAGINA = 33;
    private PdfEtiqueta() {}

    static byte[] gerar(List<String> linhas) {
        return gerarPaginas(List.of(linhas));
    }

    static byte[] gerarDocumento(List<String> linhas) {
        List<String> linhasQuebradas = quebrarLinhas(linhas);
        List<List<String>> paginas = new ArrayList<>();
        for (int inicio = 0; inicio < linhasQuebradas.size(); inicio += LINHAS_POR_PAGINA) {
            paginas.add(linhasQuebradas.subList(inicio, Math.min(inicio + LINHAS_POR_PAGINA, linhasQuebradas.size())));
        }
        return gerarPdf(paginas);
    }

    /** Uma página A5 por lista de linhas, na ordem recebida (etiquetas em lote, #89). */
    static byte[] gerarPaginas(List<List<String>> paginas) {
        return gerarPdf(paginas.stream().map(PdfEtiqueta::quebrarLinhas).toList());
    }

    private static byte[] gerarPdf(List<List<String>> paginas) {
        // objetos: 1 catálogo, 2 páginas, 3 fonte; depois, para cada página, a página e o conteúdo
        var objetos = new ArrayList<byte[]>();
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < paginas.size(); i++)
            kids.append(4 + 2 * i).append(" 0 R ");
        objetos.add("<< /Type /Catalog /Pages 2 0 R >>".getBytes(CODIFICACAO));
        objetos.add(("<< /Type /Pages /Kids [" + kids.toString().trim() + "] /Count " + paginas.size() + " >>").getBytes(CODIFICACAO));
        objetos.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>".getBytes(CODIFICACAO));
        for (int i = 0; i < paginas.size(); i++) {
            int conteudoId = 5 + 2 * i;
            objetos.add(("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 420 595] /Resources << /Font << /F1 3 0 R >> >> /Contents "
                    + conteudoId + " 0 R >>").getBytes(CODIFICACAO));
            byte[] stream = conteudo(paginas.get(i));
            objetos.add(concatenar(("<< /Length " + stream.length + " >>\nstream\n").getBytes(CODIFICACAO), stream,
                    "endstream".getBytes(CODIFICACAO)));
        }
        var pdf = new ByteArrayOutputStream();
        pdf.writeBytes("%PDF-1.4\n%âãÏÓ\n".getBytes(CODIFICACAO));
        var offsets = new ArrayList<Integer>();
        for (int i = 0; i < objetos.size(); i++) {
            offsets.add(pdf.size());
            pdf.writeBytes(((i + 1) + " 0 obj\n").getBytes(CODIFICACAO));
            pdf.writeBytes(objetos.get(i));
            pdf.writeBytes("\nendobj\n".getBytes(CODIFICACAO));
        }
        int inicioXref = pdf.size();
        int total = objetos.size() + 1;
        pdf.writeBytes(("xref\n0 " + total + "\n0000000000 65535 f \n").getBytes(CODIFICACAO));
        for (int offset : offsets)
            pdf.writeBytes(String.format(Locale.ROOT, "%010d 00000 n \n", offset).getBytes(CODIFICACAO));
        pdf.writeBytes(("trailer\n<< /Size " + total + " /Root 1 0 R >>\nstartxref\n" + inicioXref + "\n%%EOF\n").getBytes(CODIFICACAO));
        return pdf.toByteArray();
    }

    private static List<String> quebrarLinhas(List<String> linhas) {
        List<String> resultado = new ArrayList<>();
        for (String linha : linhas) {
            String texto = linha == null ? "" : linha.replaceAll("[\\p{Cntrl}]", " ");
            // Limita a largura sem cortar os campos longos aceitos pelo cadastro.
            do {
                int fim = Math.min(texto.length(), CARACTERES_POR_LINHA);
                resultado.add(texto.substring(0, fim));
                texto = texto.substring(fim);
            } while (!texto.isEmpty());
        }
        return resultado;
    }

    private static byte[] conteudo(List<String> linhas) {
        StringBuilder conteudo = new StringBuilder("BT /F1 11 Tf 16 TL 32 555 Td\n");
        for (String linha : linhas) {
            String texto = linha.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
            conteudo.append('(').append(texto).append(") Tj T*\n");
        }
        conteudo.append("ET\n");
        return conteudo.toString().getBytes(CODIFICACAO);
    }

    private static byte[] concatenar(byte[]... partes) {
        var resultado = new ByteArrayOutputStream();
        for (byte[] parte : partes) resultado.writeBytes(parte);
        return resultado.toByteArray();
    }
}
