package ru.yandex.practicum.mymarket.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import ru.yandex.practicum.mymarket.model.Item;

import java.util.List;

@Repository
public class ItemRepositoryCustomImpl implements ItemRepositoryCustom {
    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Page<Item> search(String search, Pageable pageable) {
        String condition = """
                from Item i
                where (:search = '' or
                    lower(i.title) like lower(concat('%', :search, '%')) or
                    lower(i.description) like lower(concat('%', :search, '%')))
                """;

        TypedQuery<Item> query = entityManager.createQuery(
                "select i " + condition + orderBy(pageable), Item.class);
        query.setParameter("search", search == null ? "" : search.trim());
        query.setFirstResult((int) pageable.getOffset());
        query.setMaxResults(pageable.getPageSize());

        List<Item> items = query.getResultList();

        Long total = entityManager.createQuery(
                        "select count(i) " + condition, Long.class)
                .setParameter("search", search == null ? "" : search.trim())
                .getSingleResult();

        return new PageImpl<>(items, pageable, total);
    }

    private String orderBy(Pageable pageable) {
        if (pageable.getSort().isUnsorted()) {
            return " order by i.id";
        }

        String property = pageable.getSort().iterator().next().getProperty();
        return switch (property) {
            case "title" -> " order by lower(i.title)";
            case "price" -> " order by i.price";
            default -> " order by i.id";
        };
    }
}