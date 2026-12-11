package br.com.droneshop.pedido.service;

/** CEP e telefone no formato brasileiro para os documentos impressos (DANFE e etiqueta). */
final class FormatoContato {
    private FormatoContato() {}

    static String cep(String valor) {
        return valor == null ? "" : valor.strip().replaceFirst("^([0-9]{5})-?([0-9]{3})$", "$1-$2");
    }

    static String fone(String valor) {
        return valor == null ? "" : valor.strip().replaceFirst("^([0-9]{2})([0-9]{4,5})([0-9]{4})$", "($1) $2-$3");
    }
}
