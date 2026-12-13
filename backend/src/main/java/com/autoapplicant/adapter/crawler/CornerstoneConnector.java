package com.autoapplicant.adapter.crawler;

import com.autoapplicant.config.AppProperties;
import com.autoapplicant.domain.job.JobSource;
import com.autoapplicant.domain.job.RawJobData;
import com.autoapplicant.port.out.crawler.CrawlConfig;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Fetches job listings from Cornerstone OnDemand (CSOD) ATS career sites.
 *
 * Strategy (two-phase per tenant):
 *   Phase 1 — Load the career site home page and extract an embedded JWT + API host.
 *   Phase 2 — POST to the CSOD jobs search API using the extracted JWT.
 *
 * Tenants are configured via app.cornerstone-on-demand.tenants (name + siteId).
 * Example career site URL pattern: https://{tenant}.csod.com/ux/ats/careersite/{siteId}/home
 */
@Component
public class CornerstoneConnector extends AbstractJobSourceConnector {

    private static final String HOME_URL_TEMPLATE =
            "https://%s.csod.com/ux/ats/careersite/%d/home?c=%s";
    private static final String JOBS_API_TEMPLATE =
            "%srec-job-search/external/jobs";
    /** Used when the career site does not embed its tenant-specific API host. */
    private static final String FALLBACK_API_HOST = "https://uk.api.csod.com/";
    private static final String CORNERSTONE_API_DOMAIN = ".api.csod.com";

    static final Pattern JWT_PATTERN = Pattern.compile(
            "(?:\"token\"|\"bearerToken\"|\"access_token\")\\s*:\\s*\"(eyJ[^\"]+)\"");
    static final Pattern API_HOST_PATTERN = Pattern.compile(
            "\"cloud\"\\s*:\\s*\"(https://[^\"]+api\\.csod\\.com/)\"");

    private final AppProperties appProperties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public CornerstoneConnector(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @Override
    public JobSource getSource() {
        return JobSource.CORNERSTONE_ONDEMAND;
    }

    @Override
    public void fetchJobs(CrawlConfig config) {
        List<AppProperties.CornerstoneOnDemand.Tenant> tenants =
                appProperties.getCornerstoneOnDemand().getTenants();
        if (tenants.isEmpty()) {
            log.info("CSOD: no tenants configured (app.cornerstone-on-demand.tenants) — skipping");
            return;
        }

        int count = 0;

        for (AppProperties.CornerstoneOnDemand.Tenant tenant : tenants) {
            try {
                Thread.sleep(config.delayMs());
                List<RawJobData> tenantJobs = crawlTenant(tenant, config);
                for (RawJobData job : tenantJobs) {
                    config.onJobFound().accept(job);
                    count++;
                }
                log.info("CSOD: tenant '{}' — {} jobs collected", tenant.getName(), tenantJobs.size());
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                log.warn("CSOD: interrupted, returning {} results so far", count);
                break;
            } catch (Exception e) {
                log.warn("CSOD: failed to crawl tenant '{}': {}", tenant.getName(), e.getMessage());
            }
        }

        log.info("CSOD crawl complete: {} jobs from {} tenants", count, tenants.size());
    }

    /**
     * The jobs search endpoint on the API host the home page names, or on the global host when it
     * names none. Empty unless that host is a public Cornerstone API host: the tenant's bearer
     * token is posted there, and the pattern alone also matches a path such as
     * {@code https://attacker.example/x.api.csod.com/}.
     */
    Optional<String> jobsApiUrl(String pageHtml) {
        String apiHost = extractGroup(API_HOST_PATTERN, pageHtml);
        if (apiHost == null) {
            apiHost = FALLBACK_API_HOST;
            log.info("CSOD: API host not found in page, using fallback: {}", apiHost);
        }
        String url = String.format(JOBS_API_TEMPLATE, apiHost);
        boolean trusted = isCornerstoneApiHost(url) && UrlSafetyValidator.isSafeHttpUrl(url);
        return trusted ? Optional.of(url) : Optional.empty();
    }

    private static boolean isCornerstoneApiHost(String url) {
        try {
            String host = URI.create(url).getHost();
            return host != null && host.toLowerCase(Locale.ROOT).endsWith(CORNERSTONE_API_DOMAIN);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private List<RawJobData> crawlTenant(AppProperties.CornerstoneOnDemand.Tenant tenant,
                                          CrawlConfig config) throws Exception {
        String tenantName = tenant.getName();
        int siteId = tenant.getSiteId();

        // Phase 1: extract JWT and API host from the career site home page
        String homeUrl = String.format(HOME_URL_TEMPLATE, tenantName, siteId, tenantName);
        log.info("CSOD [{}]: fetching home page to extract JWT — {}", tenantName, homeUrl);

        String pageHtml = SafeJsoupFetcher.PUBLIC_ONLY
                .requireBody(homeUrl, c -> c.userAgent(USER_AGENT).timeout(20000));

        String jwt = extractGroup(JWT_PATTERN, pageHtml);
        if (jwt == null) {
            log.warn("CSOD [{}]: could not extract JWT from home page — skipping tenant", tenantName);
            return List.of();
        }

        Optional<String> namedApi = jobsApiUrl(pageHtml);
        if (namedApi.isEmpty()) {
            log.warn("CSOD [{}]: API host is not a resolvable public Cornerstone host - skipping tenant", tenantName);
            return List.of();
        }

        // Phase 2: paginate through the jobs API
        String jobsApiUrl = namedApi.get();
        List<RawJobData> results = new ArrayList<>();
        int pageNumber = 1;
        int pageSize = 100;
        int totalCount = Integer.MAX_VALUE;
        int consecutiveBlankPages = 0;
        final int MAX_BLANK_PAGES = 3;

        while (results.size() < totalCount && pageNumber <= config.maxPages()) {
            log.info("CSOD [{}]: fetching jobs page {} ({} jobs so far / {} total)",
                    tenantName, pageNumber, results.size(), totalCount == Integer.MAX_VALUE ? "?" : totalCount);

            String requestBody = String.format(
                    "{\"careerSiteId\":%d,\"pageNumber\":%d,\"pageSize\":%d}",
                    siteId, pageNumber, pageSize);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(jwt);

            HttpEntity<String> entity = new HttpEntity<>(requestBody, headers);
            ResponseEntity<String> response = restTemplate.postForEntity(jobsApiUrl, entity, String.class);

            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                log.warn("CSOD [{}]: API returned {} on page {}", tenantName, response.getStatusCode(), pageNumber);
                break;
            }

            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode data = root.path("data");
            totalCount = data.path("totalCount").asInt(0);
            JsonNode requisitions = data.path("requisitions");

            if (!requisitions.isArray() || requisitions.isEmpty()) {
                log.info("CSOD [{}]: no requisitions on page {}, stopping", tenantName, pageNumber);
                break;
            }

            int newOnPage = 0;
            for (JsonNode req : requisitions) {
                String reqId = requisitionId(req);
                if (reqId == null) continue;

                String guid = guidFor(tenantName, reqId);
                if (config.isKnownGuid().test(guid)) {
                    // Seen alive — say so, or the expiry sweep will retire an open role.
                    config.onKnownJobSeen().accept(guid);
                    log.debug("CSOD [{}]: skipping known guid {}", tenantName, guid);
                    continue;
                }

                results.add(toRawJobData(req, tenantName, siteId));
                newOnPage++;
            }

            if (newOnPage == 0) {
                if (++consecutiveBlankPages >= MAX_BLANK_PAGES) {
                    log.info("CSOD [{}]: {} consecutive pages with no new jobs — stopping", tenantName, MAX_BLANK_PAGES);
                    break;
                }
            } else {
                consecutiveBlankPages = 0;
            }

            pageNumber++;
        }

        return results;
    }

    /** Maps one requisition; null when it has neither {@code req_id} nor {@code id}. */
    RawJobData toRawJobData(JsonNode req, String tenantName, int siteId) {
        String reqId = requisitionId(req);
        if (reqId == null) return null;

        String title = req.path("title").asString("");
        String jobReqId = req.path("job_req_id").asString(reqId);
        String city = req.path("city").asString("");
        String country = req.path("country").asString("");
        String location = city.isBlank() ? country : (country.isBlank() ? city : city + ", " + country);
        String description = req.path("description").asString("");
        String datePosted = req.path("date_posted").asString(req.path("created_date").asString(""));

        String jobUrl = "https://" + tenantName + ".csod.com/ux/ats/careersite/" + siteId
                + "/app?type=job&id=" + reqId + "&c=" + tenantName;

        String content = buildContent(title, tenantName, jobReqId, location, description, datePosted, jobUrl);

        return new RawJobData(
                JobSource.CORNERSTONE_ONDEMAND,
                guidFor(tenantName, reqId),
                jobUrl,
                content,
                req.toString(),
                Instant.now(),
                List.of(),
                null
        );
    }

    private static String requisitionId(JsonNode req) {
        String reqId = req.path("req_id").asString(null);
        return reqId != null ? reqId : req.path("id").asString(null);
    }

    private static String guidFor(String tenantName, String reqId) {
        return "csod-" + tenantName + "-" + reqId;
    }

    private String buildContent(String title, String tenant, String jobReqId,
                                 String location, String description,
                                 String datePosted, String url) {
        StringBuilder sb = new StringBuilder();
        if (!title.isBlank())      sb.append("Title: ").append(title).append('\n');
        sb.append("Company: ").append(tenant).append('\n');
        if (!jobReqId.isBlank())   sb.append("Req ID: ").append(jobReqId).append('\n');
        if (!location.isBlank())   sb.append("Location: ").append(location).append('\n');
        if (!datePosted.isBlank()) sb.append("Posted: ").append(datePosted).append('\n');
        sb.append("URL: ").append(url).append('\n');
        if (!description.isBlank()) {
            sb.append("Description: ").append(Jsoup.parse(description).text()).append('\n');
        }
        return sb.toString();
    }

    String extractGroup(Pattern pattern, String input) {
        Matcher m = pattern.matcher(input);
        return m.find() ? m.group(1) : null;
    }
}
