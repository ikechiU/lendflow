package dev.ikechi.lendflow.web;

import org.springframework.http.HttpStatus;

/** An error that maps straight to an RFC 7807 problem with the given status, title and detail. */
public class ApiProblemException extends RuntimeException {

	private final HttpStatus status;

	private final String title;

	public ApiProblemException(HttpStatus status, String title, String detail) {
		super(detail);
		this.status = status;
		this.title = title;
	}

	public HttpStatus status() {
		return status;
	}

	public String title() {
		return title;
	}

}
