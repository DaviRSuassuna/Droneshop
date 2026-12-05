package br.com.droneshop.atendimento.service;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import org.jboss.resteasy.reactive.multipart.FileUpload;

import br.com.droneshop.atendimento.model.AnexoAtendimento;
import br.com.droneshop.atendimento.repository.AnexoAtendimentoRepository;
import br.com.droneshop.catalogo.service.ArmazenamentoArquivos;
import br.com.droneshop.exception.ResourceNotFoundException;
import br.com.droneshop.exception.ValidationException;
import br.com.droneshop.identidade.model.PerfilCliente;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

/** Fotos e vídeos anexados pelo cliente à avaliação e ao chamado. */
@ApplicationScoped
public class AnexoService {

    /** "Até 50 MB" no protótipo (suporte.html). */
    public static final long TAMANHO_MAXIMO = 50L * 1024 * 1024;
    public static final int MAXIMO_POR_ENVIO = 5;

    private static final Map<String, String> TIPOS = Map.of("jpg", "image/jpeg", "jpeg", "image/jpeg",
            "png", "image/png", "webp", "image/webp", "mp4", "video/mp4", "pdf", "application/pdf");

    @Inject
    EntityManager em;

    @Inject
    AnexoAtendimentoRepository anexos;

    @Inject
    ArmazenamentoArquivos armazenamento;

    public static String chave(String arquivo) {
        return "anexos/" + arquivo;
    }

    @Transactional
    public AnexoAtendimento enviar(Long idUsuario, FileUpload upload) {
        PerfilCliente cliente = em.createQuery("select p from PerfilCliente p where p.usuario.id = :u", PerfilCliente.class)
                .setParameter("u", idUsuario).getResultStream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Cliente não encontrado."));
        if (upload == null)
            throw ValidationException.of("arquivo", "Envie o arquivo (back).");
        if (upload.size() > TAMANHO_MAXIMO)
            throw ValidationException.of("arquivo", "O arquivo pode ter até 50 MB (back).");
        String nome = upload.fileName() == null ? "" : upload.fileName();
        String extensao = nome.contains(".") ? nome.substring(nome.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        String tipo = TIPOS.get(extensao);
        if (tipo == null)
            throw ValidationException.of("arquivo", "Envie foto (JPG, PNG, WEBP), vídeo MP4 ou PDF (back).");
        byte[] conteudo;
        try {
            conteudo = Files.readAllBytes(upload.filePath());
        } catch (IOException e) {
            throw new IllegalStateException("Não foi possível ler o arquivo enviado.", e);
        }
        // a assinatura do arquivo decide, como no upload das mídias (D47)
        if (!assinaturaConfere(extensao, conteudo))
            throw ValidationException.of("arquivo", "O conteúdo do arquivo não confere com a extensão (back).");
        String arquivo = UUID.randomUUID() + "." + (extensao.equals("jpeg") ? "jpg" : extensao);
        armazenamento.gravar(chave(arquivo), conteudo, tipo);
        AnexoAtendimento a = new AnexoAtendimento();
        a.setArquivo(arquivo);
        a.setNomeOriginal(nome.length() > 150 ? nome.substring(nome.length() - 150) : nome);
        a.setContentType(tipo);
        a.setTamanho(conteudo.length);
        a.setCliente(cliente);
        anexos.persist(a);
        return a;
    }

    /** Liga os anexos soltos do cliente (no máximo 5); id de outro cliente ou já usado dá 400. */
    public List<AnexoAtendimento> vincular(List<Long> ids, PerfilCliente cliente, Consumer<AnexoAtendimento> ligar) {
        if (ids == null || ids.isEmpty())
            return List.of();
        List<Long> unicos = ids.stream().distinct().toList();
        if (unicos.size() > MAXIMO_POR_ENVIO)
            throw ValidationException.of("idsAnexos", "Envie até 5 arquivos (back).");
        List<AnexoAtendimento> lista = anexos.soltosDoCliente(unicos, cliente.getId());
        if (lista.size() != unicos.size())
            throw ValidationException.of("idsAnexos", "Anexo não encontrado (back).");
        lista.forEach(ligar);
        return lista;
    }

    private static boolean assinaturaConfere(String extensao, byte[] c) {
        return switch (extensao) {
            case "jpg", "jpeg" -> comeca(c, 0, (byte) 0xFF, (byte) 0xD8, (byte) 0xFF);
            case "png" -> comeca(c, 0, (byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');
            case "webp" -> comeca(c, 0, (byte) 'R', (byte) 'I', (byte) 'F', (byte) 'F')
                    && comeca(c, 8, (byte) 'W', (byte) 'E', (byte) 'B', (byte) 'P');
            case "mp4" -> comeca(c, 4, (byte) 'f', (byte) 't', (byte) 'y', (byte) 'p');
            case "pdf" -> comeca(c, 0, (byte) '%', (byte) 'P', (byte) 'D', (byte) 'F');
            default -> false;
        };
    }

    private static boolean comeca(byte[] c, int desde, byte... assinatura) {
        return c.length >= desde + assinatura.length
                && Arrays.equals(Arrays.copyOfRange(c, desde, desde + assinatura.length), assinatura);
    }
}
