package com.turfmanagement.shop;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
@Validated
public class ShopController {

    private final EquipmentService equipmentService;
    private final OrderService orderService;

    public ShopController(EquipmentService equipmentService, OrderService orderService) {
        this.equipmentService = equipmentService;
        this.orderService = orderService;
    }

    @GetMapping("/equipment")
    public List<EquipmentResponse> equipment() {
        return equipmentService.listAll();
    }

    @PostMapping("/orders")
    public ResponseEntity<OrderResponse> create(@Valid @RequestBody CreateOrderRequest request) {
        OrderResponse created = orderService.create(request);
        return ResponseEntity.created(ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri()).body(created);
    }

    @GetMapping("/orders/{id}")
    public OrderResponse get(@PathVariable UUID id) {
        return orderService.get(id);
    }

    @GetMapping("/orders")
    public List<OrderResponse> findByEmail(@RequestParam @NotBlank @Email String email) {
        return orderService.findByEmail(email);
    }

    @PostMapping("/orders/{id}/cancel")
    public OrderResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelOrderRequest request) {
        return orderService.cancel(id, request.customerEmail());
    }
}
