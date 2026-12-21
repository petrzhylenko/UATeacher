package ua.uateacher.api.config;

import java.time.Duration;
import java.util.Arrays;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.WebContentInterceptor;

/**
 * Web wiring of the generated contracts (D-99): the API interfaces carry paths relative to the spec's server URL,
 * so a controller implementing a parent interface gets {@value #BASE_PATH}, a student one
 * {@value #STUDENT_BASE_PATH}; cache headers of the binary
 * endpoints are set by path.
 */
@Configuration(proxyBeanMethods = false)
public class WebConfig implements WebMvcConfigurer {
    public static final String BASE_PATH = "/api/parent";
    public static final String STUDENT_BASE_PATH = "/api/student";
    private static final String CONTRACT_PACKAGE = "ua.uateacher.contract.api";
    private static final String STUDENT_CONTRACT_PACKAGE = "ua.uateacher.contract.student.api";

    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        configurer.addPathPrefix(BASE_PATH, type -> implementsContract(type, CONTRACT_PACKAGE));
        configurer.addPathPrefix(STUDENT_BASE_PATH, type -> implementsContract(type, STUDENT_CONTRACT_PACKAGE));
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        WebContentInterceptor cache = new WebContentInterceptor();
        cache.addCacheMapping(
                CacheControl.maxAge(Duration.ofHours(1)).cachePrivate(), BASE_PATH + "/document-versions/*/file");
        cache.addCacheMapping(
                CacheControl.maxAge(Duration.ofDays(1)).cachePrivate(), BASE_PATH + "/document-versions/*/pages/*");
        registry.addInterceptor(cache).addPathPatterns(BASE_PATH + "/document-versions/**");
    }

    static boolean implementsContract(Class<?> type, String contractPackage) {
        return Arrays.stream(type.getInterfaces()).anyMatch(i -> contractPackage.equals(i.getPackageName()));
    }
}
