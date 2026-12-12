package gr.hua.streetfoodgo.repository;

import gr.hua.streetfoodgo.domain.Shop;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ShopRepository extends JpaRepository<Shop, Long> {
    List<Shop> findByOwnerId(Long ownerId);
    List<Shop> findByAreaIgnoreCase(String area);
    List<Shop> findByCuisineIgnoreCase(String cuisine);
    List<Shop> findByAreaIgnoreCaseAndCuisineIgnoreCase(String area, String cuisine);
}