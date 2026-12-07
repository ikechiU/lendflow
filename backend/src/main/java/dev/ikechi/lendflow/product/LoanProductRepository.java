package dev.ikechi.lendflow.product;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LoanProductRepository extends JpaRepository<LoanProduct, Long> {

	List<LoanProduct> findAllByOrderByActiveDescNameAsc();

	List<LoanProduct> findByActiveTrueOrderByNameAsc();

	boolean existsByCode(String code);

}
