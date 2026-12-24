package com.elearning.user.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.enrollment.dto.EnrollmentDtos.EnrollmentResponse;
import com.elearning.enrollment.service.EnrollmentService;
import com.elearning.order.dto.OrderDtos.OrderResponse;
import com.elearning.order.entity.OrderStatus;
import com.elearning.order.repository.OrderRepository;
import com.elearning.organization.entity.MemberStatus;
import com.elearning.organization.repository.OrgMemberRepository;
import com.elearning.user.dto.AccountDtos.*;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

/** Admin "user detail" page: profile, learning, purchases, organisations and sign-in activity in one call. */
@Service
@RequiredArgsConstructor
public class UserOverviewService {
    private final UserRepository userRepository;
    private final AccountService accountService;
    private final EnrollmentService enrollmentService;
    private final OrderRepository orderRepository;
    private final OrgMemberRepository memberRepository;

    @Transactional(readOnly = true)
    public UserDetailResponse details(Long userId) {
        User u = userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        List<EnrollmentResponse> enrollments = enrollmentService.myLearning(u.getEmail());
        List<OrderResponse> orders = orderRepository.findMine(u.getEmail()).stream().map(OrderResponse::from).toList();

        BigDecimal spent = orders.stream().filter(o -> o.status() == OrderStatus.PAID)
                .map(OrderResponse::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        UserStats stats = new UserStats(enrollments.size(),
                (int) enrollments.stream().filter(e -> e.completedAt() != null).count(),
                orders.stream().filter(o -> o.status() == OrderStatus.PAID).count(), spent);

        List<OrgMembership> orgs = Stream.concat(
                memberRepository.findByUserIdAndStatus(u.getId(), MemberStatus.ACTIVE).stream(),
                memberRepository.findByEmailAndStatus(u.getEmail(), MemberStatus.INVITED).stream())
                .map(m -> new OrgMembership(m.getOrganization().getId(), m.getOrganization().getName(),
                        m.getRole().name(), m.getStatus().name()))
                .toList();

        return new UserDetailResponse(accountService.toProfile(u), stats, enrollments, orders, orgs,
                accountService.logins(u.getId(), PageRequest.of(0, 10)).getContent(),
                accountService.sessionsOf(u.getId()).size());
    }
}
