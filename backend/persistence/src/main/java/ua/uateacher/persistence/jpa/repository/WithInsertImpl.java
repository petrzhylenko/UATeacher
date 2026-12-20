package ua.uateacher.persistence.jpa.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.transaction.annotation.Transactional;

/** Fragment implementation of {@link WithInsert}, shared by every repository that declares it. */
class WithInsertImpl<T> implements WithInsert<T> {
    @PersistenceContext
    private EntityManager em;

    @Override
    @Transactional
    public <S extends T> S insert(S entity) {
        em.persist(entity);
        return entity;
    }
}
