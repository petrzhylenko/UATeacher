package ua.uateacher.persistence.jpa.repository;

/**
 * Explicit INSERT ({@code persist}) for entities whose id is assigned by the application (UUIDv7, X1). Spring
 * Data's {@code save} would treat an entity with an id as existing and {@code merge} it (an extra SELECT);
 * versioned entities ({@code @Version} null = new) may use {@code save} for both.
 */
public interface WithInsert<T> {
    <S extends T> S insert(S entity);
}
