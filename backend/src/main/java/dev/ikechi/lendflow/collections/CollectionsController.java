package dev.ikechi.lendflow.collections;

import java.util.List;

import dev.ikechi.lendflow.collections.CollectionDtos.Note;
import dev.ikechi.lendflow.collections.CollectionDtos.NoteRequest;
import dev.ikechi.lendflow.collections.CollectionDtos.Queue;
import dev.ikechi.lendflow.dashboard.Portfolio.Bucket;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Collections")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasAnyRole('LOAN_OFFICER', 'ADMIN')")
public class CollectionsController {

	private final CollectionsService collections;

	public CollectionsController(CollectionsService collections) {
		this.collections = collections;
	}

	@GetMapping("/api/v1/collections")
	@Operation(summary = "Late loans, most overdue first, with the last contact and promise to pay (officer, admin)."
			+ " bucket=D31_60 keeps one aging bucket")
	public Queue queue(@RequestParam(required = false) Bucket bucket) {
		return collections.queue(bucket);
	}

	@GetMapping("/api/v1/loans/{id}/collection-notes")
	@Operation(summary = "Contacts with the borrower about late payments, newest first (officer, admin)")
	public List<Note> notes(@PathVariable long id) {
		return collections.notes(id);
	}

	@PostMapping("/api/v1/loans/{id}/collection-notes")
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Log a contact with the borrower; a promise to pay needs an amount and a date within 60 days"
			+ " (officer, admin)")
	public Note add(@PathVariable long id, @Valid @RequestBody NoteRequest request, Authentication authentication) {
		return collections.add(Long.parseLong(authentication.getName()), id, request);
	}

}
