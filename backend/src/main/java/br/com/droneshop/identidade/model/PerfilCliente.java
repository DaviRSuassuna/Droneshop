package br.com.droneshop.identidade.model;

import java.time.LocalDate;

import br.com.droneshop.model.DefaultEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

// Só os campos do diagrama, sem rotas: criado pela #16 para os pedidos da carga; a #19 completa.
@Entity
@Table(name = "perfil_cliente")
public class PerfilCliente extends DefaultEntity {

    @Column(name = "tipo_pessoa", nullable = false)
    private TipoPessoa tipoPessoa;

    @Column(nullable = false, length = 150)
    private String nome;

    // CPF ou CNPJ só com dígitos; pode estar ausente no cadastro ou após anonimização (#46)
    @Column(unique = true, length = 14)
    private String documento;

    @Column(length = 11)
    private String telefone;

    @Column(name = "data_nascimento")
    private LocalDate dataNascimento;

    @Column(name = "perfil_piloto")
    private PerfilPiloto perfilPiloto;

    @Column(name = "id_cliente_gateway", length = 120)
    private String idClienteGateway;

    @OneToOne(optional = false)
    @JoinColumn(name = "usuario_id", nullable = false, unique = true)
    private Usuario usuario;

    public TipoPessoa getTipoPessoa() {
        return tipoPessoa;
    }

    public void setTipoPessoa(TipoPessoa tipoPessoa) {
        this.tipoPessoa = tipoPessoa;
    }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public String getDocumento() {
        return documento;
    }

    public void setDocumento(String documento) {
        this.documento = documento;
    }

    public String getTelefone() {
        return telefone;
    }

    public void setTelefone(String telefone) {
        this.telefone = telefone;
    }

    public LocalDate getDataNascimento() {
        return dataNascimento;
    }

    public void setDataNascimento(LocalDate dataNascimento) {
        this.dataNascimento = dataNascimento;
    }

    public PerfilPiloto getPerfilPiloto() {
        return perfilPiloto;
    }

    public void setPerfilPiloto(PerfilPiloto perfilPiloto) {
        this.perfilPiloto = perfilPiloto;
    }

    public String getIdClienteGateway() {
        return idClienteGateway;
    }

    public void setIdClienteGateway(String idClienteGateway) {
        this.idClienteGateway = idClienteGateway;
    }

    public Usuario getUsuario() {
        return usuario;
    }

    public void setUsuario(Usuario usuario) {
        this.usuario = usuario;
    }
}
