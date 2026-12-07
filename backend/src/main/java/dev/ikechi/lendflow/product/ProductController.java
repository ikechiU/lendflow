package dev.ikechi.lendflow.product;

import java.util.List;

import dev.ikechi.lendflow.product.ProductDtos.ProductRequest;
import dev.ikechi.lendflow.product.ProductDtos.ProductResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/products")
@Tag(name = "Products")
@SecurityRequirement(name = "bearer")
public class ProductController {

	private final ProductService service;

	public ProductController(ProductService service) {
		this.service = service;
	}

	@GetMapping
	@Operation(summary = "Loan products. Borrowers and officers see active ones; admins can add includeInactive=true")
	public List<ProductResponse> list(@RequestParam(defaultValue = "false") boolean includeInactive,
			Authentication authentication) {
		return service.list(includeInactive && isAdmin(authentication));
	}

	@GetMapping("/{id}")
	@Operation(summary = "One loan product")
	public ProductResponse get(@PathVariable long id, Authentication authentication) {
		return service.get(id, isAdmin(authentication));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Create a loan product (admin)")
	public ProductResponse create(@Valid @RequestBody ProductRequest request) {
		return service.create(request);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Replace a loan product's terms (admin). Send the version you edited.")
	public ProductResponse update(@PathVariable long id, @Valid @RequestBody ProductRequest request) {
		return service.update(id, request);
	}

	private static boolean isAdmin(Authentication authentication) {
		return authentication.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
	}

}
