package br.com.droneshop.atendimento.model;

import br.com.droneshop.identidade.model.PerfilCliente;
import br.com.droneshop.model.DefaultEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Foto ou vídeo que o cliente anexa à avaliação ou ao chamado (protótipo: produto.html e suporte.html).
 * O cliente envia antes de publicar; o anexo fica solto até a avaliação ou a mensagem o vincular.
 * Arquivo no mesmo bucket das mídias (D42), chave anexos/{arquivo}; URL /midias/arquivos/{arquivo}.
 */
@Entity
@Table(name = "anexo_atendimento")
public class AnexoAtendimento extends DefaultEntity {

    // nome gerado (uuid.ext): é o que aparece na URL
    @Column(nullable = false, unique = true, length = 60)
    private String arquivo;

    @Column(name = "nome_original", nullable = false, length = 150)
    private String nomeOriginal;

    @Column(name = "content_type", nullable = false, length = 60)
    private String contentType;

    @Column(nullable = false)
    private long tamanho;

    @ManyToOne(optional = false)
    @JoinColumn(name = "id_perfil_cliente", nullable = false)
    private PerfilCliente cliente;

    @ManyToOne
    @JoinColumn(name = "id_avaliacao")
    private Avaliacao avaliacao;

    @ManyToOne
    @JoinColumn(name = "id_mensagem_chamado")
    private MensagemChamado mensagem;

    public String getUrl() {
        return "/midias/arquivos/" + arquivo;
    }

    public String getArquivo() {
        return arquivo;
    }

    public void setArquivo(String arquivo) {
        this.arquivo = arquivo;
    }

    public String getNomeOriginal() {
        return nomeOriginal;
    }

    public void setNomeOriginal(String nomeOriginal) {
        this.nomeOriginal = nomeOriginal;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public long getTamanho() {
        return tamanho;
    }

    public void setTamanho(long tamanho) {
        this.tamanho = tamanho;
    }

    public PerfilCliente getCliente() {
        return cliente;
    }

    public void setCliente(PerfilCliente cliente) {
        this.cliente = cliente;
    }

    public Avaliacao getAvaliacao() {
        return avaliacao;
    }

    public void setAvaliacao(Avaliacao avaliacao) {
        this.avaliacao = avaliacao;
    }

    public MensagemChamado getMensagem() {
        return mensagem;
    }

    public void setMensagem(MensagemChamado mensagem) {
        this.mensagem = mensagem;
    }
}
