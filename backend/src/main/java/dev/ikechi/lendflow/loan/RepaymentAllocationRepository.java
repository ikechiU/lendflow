package dev.ikechi.lendflow.loan;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RepaymentAllocationRepository extends JpaRepository<RepaymentAllocation, Long> {

	List<RepaymentAllocation> findByRepaymentIdIn(Collection<Long> repaymentIds);

}
