package com.elearning.organization.controller;

import com.elearning.order.dto.OrderDtos.OrderResponse;
import com.elearning.organization.dto.OrgDtos.*;
import com.elearning.organization.service.OrgCheckoutService;
import com.elearning.organization.service.OrgSeatService;
import com.elearning.organization.service.OrgSubscriptionService;
import com.elearning.organization.service.OrganizationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Organisation-level permissions (ADMIN / MEMBER) are checked in the services; platform admins can see all. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/organizations")
public class OrganizationController {
    private final OrganizationService organizations;
    private final OrgSeatService seats;
    private final OrgSubscriptionService subscriptions;
    private final OrgCheckoutService checkout;

    // ---------- organisations ----------

    @PostMapping
    public ResponseEntity<OrgDetail> create(Authentication auth, @Valid @RequestBody OrgRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(organizations.create(auth.getName(), request));
    }

    @GetMapping("/mine")
    public List<OrgSummary> mine(Authentication auth) { return organizations.mine(auth.getName()); }

    @GetMapping
    @PreAuthorize("hasAuthority('organizations.manage')")
    public List<OrgSummary> all() { return organizations.all(); }

    @GetMapping("/{id}")
    public OrgDetail detail(@PathVariable Long id, Authentication auth) { return organizations.detail(id, auth.getName()); }

    @PutMapping("/{id}")
    public OrgDetail update(@PathVariable Long id, Authentication auth, @Valid @RequestBody OrgRequest request) {
        return organizations.update(id, auth.getName(), request);
    }

    // ---------- members & invitations ----------

    @GetMapping("/{id}/members")
    public List<MemberResponse> members(@PathVariable Long id, Authentication auth) { return organizations.members(id, auth.getName()); }

    @PostMapping("/{id}/members")
    public List<MemberResponse> invite(@PathVariable Long id, Authentication auth, @Valid @RequestBody InviteRequest request) {
        return organizations.invite(id, auth.getName(), request);
    }

    @PutMapping("/{id}/members/{memberId}")
    public MemberResponse changeRole(@PathVariable Long id, @PathVariable Long memberId, Authentication auth,
                                     @Valid @RequestBody RoleRequest request) {
        return organizations.changeRole(id, memberId, request.role(), auth.getName());
    }

    @DeleteMapping("/{id}/members/{memberId}")
    public ResponseEntity<Void> removeMember(@PathVariable Long id, @PathVariable Long memberId, Authentication auth) {
        organizations.remove(id, memberId, auth.getName());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/invitations")
    public List<InvitationResponse> invitations(Authentication auth) { return organizations.invitations(auth.getName()); }

    @PostMapping("/invitations/{memberId}/accept")
    public OrgSummary accept(@PathVariable Long memberId, Authentication auth) { return organizations.accept(memberId, auth.getName()); }

    @DeleteMapping("/invitations/{memberId}")
    public ResponseEntity<Void> decline(@PathVariable Long memberId, Authentication auth) {
        organizations.decline(memberId, auth.getName());
        return ResponseEntity.noContent().build();
    }

    // ---------- seats ----------

    @GetMapping("/{id}/licenses")
    public List<LicenseResponse> licenses(@PathVariable Long id, Authentication auth) { return seats.licenses(id, auth.getName()); }

    @PostMapping("/{id}/licenses/{licenseId}/assignments")
    public LicenseResponse assign(@PathVariable Long id, @PathVariable Long licenseId, Authentication auth,
                                  @Valid @RequestBody AssignRequest request) {
        return seats.assign(id, licenseId, request.memberId(), auth.getName());
    }

    @DeleteMapping("/{id}/licenses/{licenseId}/assignments/{userId}")
    public LicenseResponse unassign(@PathVariable Long id, @PathVariable Long licenseId, @PathVariable Long userId,
                                    Authentication auth) {
        return seats.unassign(id, licenseId, userId, auth.getName());
    }

    // ---------- subscriptions ----------

    @GetMapping("/{id}/subscriptions")
    public List<SubscriptionResponse> orgSubscriptions(@PathVariable Long id, Authentication auth) {
        organizations.detail(id, auth.getName()); // membership check
        return subscriptions.forOrganization(id);
    }

    @GetMapping("/subscriptions/active")
    @PreAuthorize("hasAuthority('organizations.manage')")
    public List<SubscriptionResponse> activeSubscriptions() { return subscriptions.allActive(); }

    @PostMapping("/subscriptions/{subscriptionId}/distribute")
    @PreAuthorize("hasAuthority('organizations.manage')")
    public List<DistributionLine> distribute(@PathVariable Long subscriptionId) { return subscriptions.distribute(subscriptionId); }

    // ---------- buying ----------

    @PostMapping("/{id}/quote")
    public OrgQuote quote(@PathVariable Long id, Authentication auth, @Valid @RequestBody OrgPurchaseRequest request) {
        return checkout.quote(id, auth.getName(), request);
    }

    @PostMapping("/{id}/checkout")
    public ResponseEntity<OrderResponse> buy(@PathVariable Long id, Authentication auth, @Valid @RequestBody OrgPurchaseRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(checkout.checkout(id, auth.getName(), request));
    }

    @GetMapping("/{id}/orders")
    public List<OrderResponse> orders(@PathVariable Long id, Authentication auth) { return checkout.orders(id, auth.getName()); }

    @GetMapping("/{id}/progress")
    public com.elearning.organization.service.OrganizationService.ProgressPage progress(
            @PathVariable Long id, Authentication auth, @RequestParam(required = false) String q,
            @RequestParam(required = false) Long courseId, @RequestParam(required = false) Boolean completed,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return organizations.progress(id, auth.getName(), q, courseId, completed, com.elearning.common.util.Paging.of(page, size));
    }
}
