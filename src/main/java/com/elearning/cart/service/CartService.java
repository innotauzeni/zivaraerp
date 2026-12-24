package com.elearning.cart.service;

import com.elearning.cart.dto.CartDtos.CartItemResponse;
import com.elearning.cart.dto.CartDtos.CartResponse;
import com.elearning.cart.entity.CartItem;
import com.elearning.cart.repository.CartItemRepository;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.entity.Course;
import com.elearning.course.service.CourseService;
import com.elearning.order.service.PricingService;
import com.elearning.payment.PaymentProperties;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CartService {
    private final CartItemRepository cartRepository;
    private final UserRepository userRepository;
    private final CourseService courseService;
    private final PurchaseRules purchaseRules;
    private final PricingService pricingService;
    private final StorageService storageService;
    private final PaymentProperties paymentProperties;

    /** @param couponCode optional; previews the discount without reserving the coupon */
    @Transactional(readOnly = true)
    public CartResponse get(String email, String couponCode) {
        return toResponse(courses(cartRepository.findByUserId(user(email).getId())), couponCode);
    }

    /** Prices specific courses ("buy now") with the same rules as checkout, without using the cart. */
    @Transactional(readOnly = true)
    public CartResponse quote(String email, List<Long> courseIds, String couponCode) {
        User user = user(email);
        List<Course> list = courseIds.stream().distinct().map(courseService::find).toList();
        list.forEach(c -> purchaseRules.requirePurchasable(user, c));
        return toResponse(list, couponCode);
    }

    @Transactional
    public CartResponse add(String email, Long courseId) {
        User user = user(email);
        Course course = courseService.find(courseId);
        purchaseRules.requirePurchasable(user, course);
        if (cartRepository.existsByUserIdAndCourseId(user.getId(), courseId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Course is already in your cart");
        }
        CartItem item = new CartItem();
        item.setUser(user);
        item.setCourse(course);
        cartRepository.save(item);
        return toResponse(courses(cartRepository.findByUserId(user.getId())), null);
    }

    @Transactional
    public CartResponse remove(String email, Long courseId) {
        User user = user(email);
        CartItem item = cartRepository.findByUserIdAndCourseId(user.getId(), courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Course is not in your cart"));
        cartRepository.delete(item);
        cartRepository.flush();
        return toResponse(courses(cartRepository.findByUserId(user.getId())), null);
    }

    @Transactional
    public void clear(String email) {
        cartRepository.deleteAllByUserId(user(email).getId());
    }

    private static List<Course> courses(List<CartItem> items) {
        return items.stream().map(CartItem::getCourse).toList();
    }

    private CartResponse toResponse(List<Course> courses, String couponCode) {
        PricingService.Quote quote = pricingService.quote(courses, couponCode);
        List<CartItemResponse> rows = quote.lines().stream().map(l -> {
            Course c = l.course();
            return new CartItemResponse(c.getId(), c.getTitle(), c.getSlug(),
                    storageService.publicUrl(c.getThumbnailKey()), c.getInstructor().getFullName(),
                    l.listPrice(), l.discount(), l.price());
        }).toList();
        return new CartResponse(rows, rows.size(), paymentProperties.currency(), quote.subtotal(), quote.discount(),
                quote.total(), quote.couponCode(), quote.couponError());
    }

    private User user(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
