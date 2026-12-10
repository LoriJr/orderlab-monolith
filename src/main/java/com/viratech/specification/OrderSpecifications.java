package com.viratech.specification;

import com.viratech.enums.NotificationStatus;
import com.viratech.models.NotificationTask;
import com.viratech.models.Order;
import org.springframework.data.jpa.domain.Specification;

import java.util.Locale;

public final class OrderSpecifications {

    private OrderSpecifications(){}

    public static Specification<Order> hasNotificationStatus(
            NotificationStatus status
    ){
        return (root, query, cb) -> {
            if(status == null){
                return cb.conjunction();
            }

            var subquery = query.subquery(Integer.class);
            var task = subquery.from(NotificationTask.class);

            subquery.select(cb.literal(1))
                    .where(
                            cb.equal(task.get("orderId"), root.get("id")),
                            cb.equal(task.get("status"), status)
                    );

            return cb.exists(subquery);
        };
    }

    public static Specification<Order> customerNameContains(String customerName) {
        return (root, query, cb) -> {
            if (customerName == null || customerName.isBlank()) {
                return cb.conjunction();
            }

            return cb.like(
                    cb.lower(root.get("customerName")),
                    "%" + customerName.strip().toLowerCase(Locale.ROOT) + "%"
            );
        };
    }
}
