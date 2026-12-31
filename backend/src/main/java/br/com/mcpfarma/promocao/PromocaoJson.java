package br.com.mcpfarma.promocao;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.util.AccessPattern;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

final class PromocaoJson {

    private PromocaoJson() {
    }

    static final class Decimal extends ValueDeserializer<BigDecimal> {

        @Override
        public BigDecimal deserialize(JsonParser parser, DeserializationContext contexto) {
            if (!parser.currentToken().isNumeric()) {
                return contexto.reportInputMismatch(this, "O preço promocional deve ser numérico.");
            }
            return parser.getDecimalValue();
        }
    }

    static final class DataComFuso extends ValueDeserializer<OffsetDateTime> {

        private static final Pattern RFC3339 = Pattern.compile(
                "\\d{4}-\\d{2}-\\d{2}[Tt]\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,9})?(?:[Zz]|[+-]\\d{2}:\\d{2})");

        @Override
        public OffsetDateTime deserialize(JsonParser parser, DeserializationContext contexto) {
            if (parser.currentToken() != JsonToken.VALUE_STRING || !RFC3339.matcher(parser.getString()).matches()) {
                return contexto.reportInputMismatch(this, "Informe a data em RFC 3339 com fuso explícito.");
            }
            try {
                return OffsetDateTime.parse(parser.getString());
            } catch (DateTimeParseException erro) {
                return contexto.reportInputMismatch(this, "Data inválida.");
            }
        }
    }

    static final class Booleano extends ValueDeserializer<Boolean> {

        @Override
        public Boolean deserialize(JsonParser parser, DeserializationContext contexto) {
            return switch (parser.currentToken()) {
                case VALUE_TRUE -> true;
                case VALUE_FALSE -> false;
                default -> contexto.reportInputMismatch(this, "Ativa deve ser um booleano.");
            };
        }

        @Override
        public Boolean getNullValue(DeserializationContext contexto) {
            return contexto.reportInputMismatch(this, "Ativa deve ser um booleano.");
        }

        @Override
        public AccessPattern getNullAccessPattern() {
            return AccessPattern.DYNAMIC;
        }

        @Override
        public Boolean getAbsentValue(DeserializationContext contexto) {
            return null;
        }
    }
}
