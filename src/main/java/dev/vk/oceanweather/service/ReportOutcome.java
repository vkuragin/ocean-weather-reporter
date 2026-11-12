package dev.vk.oceanweather.service;

record ReportOutcome(
    String location, String report, boolean cached, EmailTool.DeliveryState deliveryState) {}
