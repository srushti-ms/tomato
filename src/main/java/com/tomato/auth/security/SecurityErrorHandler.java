package com.tomato.auth.security;




import com.tomato.auth.service.*;
import com.tomato.auth.security.*;
import com.tomato.auth.dto.*;
import com.tomato.auth.controller.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.common.response.ErrorResponse;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.time.Instant;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.*;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
@Component
public class SecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {
    private final ObjectMapper mapper;
    public SecurityErrorHandler(ObjectMapper mapper) { this.mapper=mapper; }
    public void commence(HttpServletRequest req, HttpServletResponse res, AuthenticationException ex) throws IOException {
        res.setHeader("WWW-Authenticate", "Bearer");
        write(req,res,401,"Unauthorized");
    }
    public void handle(HttpServletRequest req, HttpServletResponse res, AccessDeniedException ex) throws IOException {
        write(req,res,403,"Forbidden");
    }
    private void write(HttpServletRequest req, HttpServletResponse res, int status, String message) throws IOException {
        // A committed response (for example an in-flight SSE stream) cannot carry the
        // error status or body; writing into it would corrupt or abort that response.
        if (res.isCommitted()) return;
        res.setStatus(status); res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(res.getOutputStream(), new ErrorResponse(false,message,Instant.now(),req.getRequestURI(),null));
    }
}
