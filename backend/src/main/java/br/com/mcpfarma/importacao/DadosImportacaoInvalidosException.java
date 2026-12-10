package br.com.mcpfarma.importacao;

final class DadosImportacaoInvalidosException extends IllegalArgumentException {

    DadosImportacaoInvalidosException(String mensagem) {
        super(mensagem);
    }

    DadosImportacaoInvalidosException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
