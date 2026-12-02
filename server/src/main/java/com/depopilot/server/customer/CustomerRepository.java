package com.depopilot.server.customer;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface CustomerRepository extends JpaRepository<Customer, Long>, JpaSpecificationExecutor<Customer> {

    @Query("select c.id from Customer c order by c.id")
    List<Long> findAllIds();

    /** Sırasızdır; Türkçe sıralama çağıran tarafta {@code Collator} ile yapılır (veritabanı locale'ine güvenme). */
    @Query("select distinct c.city from Customer c")
    List<String> findDistinctCities();
}
