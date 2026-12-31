package ma.nobti.identity.infra.adapter;

import jakarta.servlet.http.HttpServletRequest;
import ma.nobti.identity.domain.port.CallerPort;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Component
public class RequestCaller implements CallerPort {

    @Override
    public String address() {
        HttpServletRequest request = request();
        return request == null ? null : request.getRemoteAddr();
    }

    @Override
    public String userAgent() {
        HttpServletRequest request = request();
        return request == null ? null : request.getHeader("User-Agent");
    }

    private static HttpServletRequest request() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? attributes.getRequest() : null;
    }
}
