package ma.nobti.identity.domain.port;

/** Where the current request comes from. Both are null outside of a request, for example in a job. */
public interface CallerPort {

    String address();

    String userAgent();
}
