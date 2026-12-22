package com.ssafy.mockota.ari;

import com.ssafy.mockota.ari.AriUpdateRequest.Item;
import com.ssafy.mockota.common.FieldErrorResponse;
import com.ssafy.mockota.common.OtaException;
import com.ssafy.mockota.common.OtaProperties;
import jakarta.validation.Validator;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class AriUpdateService {

    private static final String MESSAGE_TYPE = "ARI_UPDATE";

    private final PmsSignatureVerifier signatureVerifier;
    private final AriRepository repository;
    private final OtaProperties properties;
    private final JsonMapper jsonMapper;
    private final Validator validator;

    public AriUpdateService(PmsSignatureVerifier signatureVerifier, AriRepository repository,
                            OtaProperties properties, JsonMapper jsonMapper, Validator validator) {
        this.signatureVerifier = signatureVerifier;
        this.repository = repository;
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.validator = validator;
    }

    @Transactional
    public AriUpdateResponse receive(String sentAt, String signature, byte[] body) {
        signatureVerifier.verify(sentAt, signature, body);
        AriUpdateRequest request = parse(body);
        validate(request);
        Set<String> codes = request.items().stream().map(Item::productCode)
                .collect(Collectors.toCollection(TreeSet::new));
        Set<String> unknown = new TreeSet<>(codes);
        unknown.removeAll(repository.findProductCodes(codes));
        if (!unknown.isEmpty()) {
            throw new OtaException(HttpStatus.UNPROCESSABLE_ENTITY, "L014", "모르는 상품이에요.",
                    Map.of("productCodes", unknown));
        }
        int applied = (int) request.items().stream()
                .sorted(Comparator.comparing(Item::productCode).thenComparing(Item::stayDate))
                .filter(item -> repository.upsert(item, request.seq()))
                .count();
        repository.activateProducts(codes);
        return new AriUpdateResponse(applied, request.items().size() - applied);
    }

    private AriUpdateRequest parse(byte[] body) {
        try {
            AriUpdateRequest request = jsonMapper.readValue(body, AriUpdateRequest.class);
            if (request != null) {
                return request;
            }
        } catch (JacksonException e) {
            throw invalid("body", "JSON 형식이 아니에요.");
        }
        throw invalid("body", "내용이 없어요.");
    }

    private void validate(AriUpdateRequest request) {
        List<FieldErrorResponse> errors = validator.validate(request).stream()
                .map(violation -> new FieldErrorResponse(violation.getPropertyPath().toString(), violation.getMessage()))
                .toList();
        if (!errors.isEmpty()) {
            throw invalid(errors);
        }
        if (!MESSAGE_TYPE.equals(request.messageType())) {
            throw invalid("messageType", "ARI_UPDATE만 받아요.");
        }
        if (!properties.hotel().code().equals(request.hotelCode())) {
            throw invalid("hotelCode", "모르는 호텔이에요.");
        }
    }

    private static OtaException invalid(String field, String message) {
        return invalid(List.of(new FieldErrorResponse(field, message)));
    }

    private static OtaException invalid(List<FieldErrorResponse> errors) {
        return new OtaException(HttpStatus.BAD_REQUEST, "L012", "메시지 형식을 확인해 주세요.", errors);
    }
}
