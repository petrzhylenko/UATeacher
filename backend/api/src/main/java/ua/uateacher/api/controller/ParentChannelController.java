package ua.uateacher.api.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.api.ParentChannelApi;
import ua.uateacher.contract.model.ChannelBindingResponse;
import ua.uateacher.contract.model.NotificationResponse;
import ua.uateacher.contract.model.PairingCodeResponse;
import ua.uateacher.contract.model.ReportResponse;
import ua.uateacher.contract.model.ReportSummaryResponse;
import ua.uateacher.service.ChannelBindingService;
import ua.uateacher.service.NotificationService;
import ua.uateacher.service.ReportService;

/** Telegram binding, notifications and reports in the parent console (S-18.1, S-18.2). */
@RestController
@RequiredArgsConstructor
public class ParentChannelController implements ParentChannelApi {
    private final ChannelBindingService bindings;
    private final NotificationService notifications;
    private final ReportService reports;

    @Override
    public PairingCodeResponse createTelegramPairingCode() {
        return bindings.createPairingCode();
    }

    @Override
    public List<ChannelBindingResponse> listChannelBindings() {
        return bindings.list();
    }

    @Override
    public void revokeChannelBinding(UUID id) {
        bindings.revoke(id);
    }

    @Override
    public List<NotificationResponse> listNotifications(Integer limit) {
        return notifications.list(limit);
    }

    @Override
    public List<ReportSummaryResponse> listReports(Integer limit) {
        return reports.list(limit);
    }

    @Override
    public ReportResponse getReport(UUID id) {
        return reports.get(id);
    }
}
