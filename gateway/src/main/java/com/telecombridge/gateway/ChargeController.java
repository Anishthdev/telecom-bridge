package com.telecombridge.gateway;

import jakarta.validation.Valid;
import java.util.concurrent.CompletableFuture;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ChargeController {
    private final DiameterGatewayService gatewayService;

    public ChargeController(DiameterGatewayService gatewayService) {
        this.gatewayService = gatewayService;
    }

    @PostMapping("/charge")
    public CompletableFuture<ResponseEntity<ChargeResponse>> charge(@Valid @RequestBody ChargeRequest request) {
        return gatewayService.chargeAsync(request)
                .thenApply(response -> {
                    if ("ERROR".equals(response.getStatus())) {
                        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(response);
                    }
                    return ResponseEntity.ok(response);
                });
    }
}
