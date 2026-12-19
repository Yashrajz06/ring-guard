package com.ringwatch.simulator.service.impl;

import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.domain.EventType;
import com.ringwatch.contracts.request.IngestEventRequest;
import com.ringwatch.simulator.domain.FraudPattern;
import com.ringwatch.simulator.domain.HardNegativeType;
import com.ringwatch.simulator.request.StartScenarioRequest;
import com.ringwatch.simulator.request.StartScenarioRequest.RingSpec;
import com.ringwatch.simulator.service.TrafficGenerator;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

/**
 * Deterministic PRNG-driven traffic generator (spec §11).
 * <p>
 * Given identical {@code (scenarioId, seed, request, defaultBaseTime)}, every generated event,
 * timestamp, identifier, amount, fraud ring, and hard-negative cohort is bit-for-bit reproducible.
 */
@Component
public class DeterministicTrafficGenerator implements TrafficGenerator {

    private static final String CURRENCY_INR = "INR";

    @Override
    public GeneratedScenarioPlan generatePlan(
            String scenarioId,
            long seed,
            StartScenarioRequest request,
            Instant defaultBaseTime
    ) {
        Objects.requireNonNull(scenarioId, "scenarioId");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(defaultBaseTime, "defaultBaseTime");

        Random rng = new Random(seed);
        String tag = sanitizeTag(scenarioId);
        Instant baseTime = request.baseEventTime() != null ? request.baseEventTime() : defaultBaseTime;
        long windowSeconds = Math.max(60L, request.resolvedWindowMinutes() * 60L);

        List<DraftEvent> drafts = new ArrayList<>();
        List<DraftRing> draftRings = new ArrayList<>();
        List<GeneratedHardNegative> hardNegatives = new ArrayList<>();

        // 1. Normal background users (1-2 personal devices, 1 stable card, residential IP)
        generateNormalUsers(rng, tag, baseTime, windowSeconds, request.resolvedNormalAccountCount(), drafts);

        // 2. Hard negatives (families, campus Wi-Fi supernode, office Wi-Fi NAT, shared phones, device upgrades)
        int hnSeq = 1;
        hnSeq = generateFamilies(rng, tag, baseTime, windowSeconds, request.resolvedFamilyCount(), hnSeq, drafts, hardNegatives);
        hnSeq = generateSharedWifiCohort(
                rng, tag, baseTime, windowSeconds,
                request.resolvedCampusWifiUsers(), HardNegativeType.CAMPUS_WIFI, "203.0.113.10",
                hnSeq, drafts, hardNegatives);
        hnSeq = generateSharedWifiCohort(
                rng, tag, baseTime, windowSeconds,
                request.resolvedOfficeWifiUsers(), HardNegativeType.OFFICE_WIFI, "203.0.113.20",
                hnSeq, drafts, hardNegatives);
        hnSeq = generateSharedPhoneHouseholds(
                rng, tag, baseTime, windowSeconds, request.resolvedSharedPhoneHouseholds(), hnSeq, drafts, hardNegatives);
        generateDeviceReplacements(
                rng, tag, baseTime, windowSeconds, request.resolvedDeviceReplacements(), hnSeq, drafts, hardNegatives);

        // 3. Injected labeled fraud rings
        List<RingSpec> ringSpecs = request.resolvedRings();
        for (int i = 0; i < ringSpecs.size(); i++) {
            String ringId = String.format("ring_%03d", i + 1);
            injectFraudRing(rng, tag, ringId, ringSpecs.get(i), baseTime, windowSeconds, drafts, draftRings);
        }

        // 4. Sort chronologically by (occurredAt, sequenceOrder) and assign final event IDs
        drafts.sort(Comparator.comparing(DraftEvent::occurredAt).thenComparingInt(DraftEvent::sequenceOrder));

        Map<Integer, String> finalEventIdBySeq = new LinkedHashMap<>(drafts.size());
        for (int i = 0; i < drafts.size(); i++) {
            finalEventIdBySeq.put(drafts.get(i).sequenceOrder(), String.format("evt_%s_%06d", tag, i + 1));
        }

        List<IngestEventRequest> events = new ArrayList<>(drafts.size());
        Map<String, RingWindowTracker> ringCompletion = new LinkedHashMap<>();

        for (DraftEvent d : drafts) {
            String eventId = finalEventIdBySeq.get(d.sequenceOrder());
            String relatedId = d.relatedSequenceOrder() != null
                    ? finalEventIdBySeq.get(d.relatedSequenceOrder())
                    : null;
            events.add(new IngestEventRequest(
                    eventId,
                    d.type(),
                    d.occurredAt(),
                    d.accountId(),
                    d.identifiers(),
                    d.amount(),
                    d.currency(),
                    relatedId
            ));
            if (d.ringId() != null) {
                ringCompletion.compute(d.ringId(), (k, prev) -> prev == null
                        ? new RingWindowTracker(d.occurredAt(), d.occurredAt(), eventId)
                        : new RingWindowTracker(prev.firstAt(), d.occurredAt(), eventId));
            }
        }

        List<GeneratedRing> rings = new ArrayList<>(draftRings.size());
        for (DraftRing dr : draftRings) {
            RingWindowTracker tracker = ringCompletion.get(dr.ringId());
            rings.add(new GeneratedRing(
                    dr.ringId(),
                    dr.pattern(),
                    dr.accountIds(),
                    dr.sharedIdentifiers(),
                    tracker.lastEventId(),
                    tracker.firstAt(),
                    tracker.lastAt()
            ));
        }

        return new GeneratedScenarioPlan(List.copyOf(events), List.copyOf(rings), List.copyOf(hardNegatives));
    }

    private void generateNormalUsers(
            Random rng,
            String tag,
            Instant baseTime,
            long windowSeconds,
            int count,
            List<DraftEvent> drafts
    ) {
        for (int i = 1; i <= count; i++) {
            String accId = String.format("acc_%s_u%04d", tag, i);
            String primaryDevice = String.format("dev_%s_u%04d_a", tag, i);
            String secondaryDevice = rng.nextDouble() < 0.20 ? String.format("dev_%s_u%04d_b", tag, i) : primaryDevice;
            String card = String.format("card_%s_u%04d", tag, i);
            String ip = String.format("198.51.%d.%d", (i / 250) % 255, (i % 250) + 1);
            String email = String.format("user.%s.%04d@example.com", tag, i);
            String phone = String.format("+9191%08d", i);

            Instant created = baseTime.plusSeconds(nextLong(rng, 0, Math.max(1L, windowSeconds / 2)));
            addDraft(drafts, null, EventType.ACCOUNT_CREATED, created, accId,
                    idMap(primaryDevice, null, ip, email, phone, null), null, null);

            int activityCount = 1 + rng.nextInt(3);
            Instant cursor = created;
            for (int a = 0; a < activityCount; a++) {
                cursor = cursor.plusSeconds(15 + rng.nextInt(300));
                String dev = (a % 2 == 1) ? secondaryDevice : primaryDevice;
                if (a == 0) {
                    addDraft(drafts, null, EventType.LOGIN_SUCCEEDED, cursor, accId,
                            idMap(dev, null, ip, email, null, null), null, null);
                } else {
                    BigDecimal amount = randomAmount(rng, 150, 4_200);
                    EventType pType = rng.nextDouble() < 0.92
                            ? EventType.PAYMENT_SUCCEEDED
                            : EventType.PAYMENT_ATTEMPTED;
                    addDraft(drafts, null, pType, cursor, accId,
                            idMap(dev, card, ip, email, phone, null), amount, null);
                }
            }
        }
    }

    private int generateFamilies(
            Random rng,
            String tag,
            Instant baseTime,
            long windowSeconds,
            int familyCount,
            int hnSeq,
            List<DraftEvent> drafts,
            List<GeneratedHardNegative> hardNegatives
    ) {
        for (int f = 1; f <= familyCount; f++) {
            String groupId = String.format("hn_%03d", hnSeq++);
            String sharedDevice = String.format("dev_%s_fam%03d", tag, f);
            String sharedCard = String.format("card_%s_fam%03d", tag, f);
            String homeIp = String.format("192.0.2.%d", (f % 250) + 1);
            String address = String.format("flat-%d-koramangala-bengaluru", f);

            int members = 3;
            List<String> memberIds = new ArrayList<>(members);
            Instant familyFirstAt = baseTime.minus(Duration.ofDays(10));

            for (int m = 1; m <= members; m++) {
                String accId = String.format("acc_%s_fam%03d_m%d", tag, f, m);
                memberIds.add(accId);
                String email = String.format("fam%03d.member%d.%s@example.com", f, m, tag);
                String phone = String.format("+9192%04d%04d", f, m);

                // Accounts created days apart (not a signup burst)
                Instant signupAt = familyFirstAt.plus(Duration.ofDays((m - 1) * 3L)).plusSeconds(rng.nextInt(3_600));
                addDraft(drafts, null, EventType.ACCOUNT_CREATED, signupAt, accId,
                        idMap(sharedDevice, null, homeIp, email, phone, address), null, null);

                Instant payAt = baseTime.plusSeconds(nextLong(rng, 10, windowSeconds));
                addDraft(drafts, null, EventType.PAYMENT_SUCCEEDED, payAt, accId,
                        idMap(sharedDevice, sharedCard, homeIp, email, phone, address),
                        randomAmount(rng, 250, 2_800), null);
            }

            Map<String, List<String>> shared = new LinkedHashMap<>();
            shared.put(EntityType.DEVICE.requestKey(), List.of(sharedDevice));
            shared.put(EntityType.CARD.requestKey(), List.of(sharedCard));
            shared.put(EntityType.IP.requestKey(), List.of(homeIp));
            shared.put(EntityType.ADDRESS.requestKey(), List.of(address));

            hardNegatives.add(new GeneratedHardNegative(
                    groupId, HardNegativeType.FAMILY_SHARED, List.copyOf(memberIds), shared, familyFirstAt));
        }
        return hnSeq;
    }

    private int generateSharedWifiCohort(
            Random rng,
            String tag,
            Instant baseTime,
            long windowSeconds,
            int userCount,
            HardNegativeType type,
            String natIp,
            int hnSeq,
            List<DraftEvent> drafts,
            List<GeneratedHardNegative> hardNegatives
    ) {
        if (userCount <= 0) {
            return hnSeq;
        }
        String groupId = String.format("hn_%03d", hnSeq++);
        String prefix = type == HardNegativeType.CAMPUS_WIFI ? "campus" : "office";
        String sharedIp = natIp + "." + tag; // scoped per scenario while acting as a single shared NAT IP
        List<String> memberIds = new ArrayList<>(userCount);

        for (int u = 1; u <= userCount; u++) {
            String accId = String.format("acc_%s_%s_%04d", tag, prefix, u);
            memberIds.add(accId);
            String ownDevice = String.format("dev_%s_%s_%04d", tag, prefix, u);
            String ownCard = String.format("card_%s_%s_%04d", tag, prefix, u);
            String ownEmail = String.format("%s.%04d.%s@uni.edu", prefix, u, tag);
            String ownPhone = String.format("+9193%08d", (type.ordinal() * 100_000) + u);

            Instant loginAt = baseTime.plusSeconds(nextLong(rng, 0, windowSeconds));
            addDraft(drafts, null, EventType.LOGIN_SUCCEEDED, loginAt, accId,
                    idMap(ownDevice, null, sharedIp, ownEmail, ownPhone, null), null, null);

            if (rng.nextDouble() < 0.65) {
                Instant payAt = loginAt.plusSeconds(20 + rng.nextInt(240));
                addDraft(drafts, null, EventType.PAYMENT_SUCCEEDED, payAt, accId,
                        idMap(ownDevice, ownCard, sharedIp, ownEmail, ownPhone, null),
                        randomAmount(rng, 80, 1_500), null);
            }
        }

        Map<String, List<String>> shared = Map.of(EntityType.IP.requestKey(), List.of(sharedIp));
        hardNegatives.add(new GeneratedHardNegative(groupId, type, List.copyOf(memberIds), shared, baseTime));
        return hnSeq;
    }

    private int generateSharedPhoneHouseholds(
            Random rng,
            String tag,
            Instant baseTime,
            long windowSeconds,
            int householdCount,
            int hnSeq,
            List<DraftEvent> drafts,
            List<GeneratedHardNegative> hardNegatives
    ) {
        for (int h = 1; h <= householdCount; h++) {
            String groupId = String.format("hn_%03d", hnSeq++);
            String sharedPhone = String.format("+91804000%04d", h);
            String sharedAddress = String.format("house-%d-indiranagar-%s", h, tag);
            List<String> memberIds = new ArrayList<>(2);

            for (int r = 1; r <= 2; r++) {
                String accId = String.format("acc_%s_hh%03d_r%d", tag, h, r);
                memberIds.add(accId);
                String ownDev = String.format("dev_%s_hh%03d_r%d", tag, h, r);
                String ownCard = String.format("card_%s_hh%03d_r%d", tag, h, r);
                String ownIp = String.format("198.18.%d.%d", h % 250, r + 10);

                Instant createdAt = baseTime.minus(Duration.ofDays(5L * r));
                addDraft(drafts, null, EventType.ACCOUNT_CREATED, createdAt, accId,
                        idMap(ownDev, null, ownIp, null, sharedPhone, sharedAddress), null, null);

                Instant payAt = baseTime.plusSeconds(nextLong(rng, 5, windowSeconds));
                addDraft(drafts, null, EventType.PAYMENT_SUCCEEDED, payAt, accId,
                        idMap(ownDev, ownCard, ownIp, null, sharedPhone, sharedAddress),
                        randomAmount(rng, 300, 1_900), null);
            }

            Map<String, List<String>> shared = new LinkedHashMap<>();
            shared.put(EntityType.PHONE.requestKey(), List.of(sharedPhone));
            shared.put(EntityType.ADDRESS.requestKey(), List.of(sharedAddress));
            hardNegatives.add(new GeneratedHardNegative(
                    groupId, HardNegativeType.SHARED_HOUSEHOLD_PHONE, List.copyOf(memberIds), shared, baseTime));
        }
        return hnSeq;
    }

    private void generateDeviceReplacements(
            Random rng,
            String tag,
            Instant baseTime,
            long windowSeconds,
            int count,
            int hnSeq,
            List<DraftEvent> drafts,
            List<GeneratedHardNegative> hardNegatives
    ) {
        for (int d = 1; d <= count; d++) {
            String groupId = String.format("hn_%03d", hnSeq++);
            String accId = String.format("acc_%s_upg%03d", tag, d);
            String oldDevice = String.format("dev_%s_upg%03d_old", tag, d);
            String newDevice = String.format("dev_%s_upg%03d_new", tag, d);
            String card = String.format("card_%s_upg%03d", tag, d);
            String ip = String.format("198.19.10.%d", d);

            Instant t1 = baseTime.plusSeconds(nextLong(rng, 0, windowSeconds / 3));
            Instant t2 = t1.plusSeconds(300 + rng.nextInt(600));

            addDraft(drafts, null, EventType.LOGIN_SUCCEEDED, t1, accId,
                    idMap(oldDevice, null, ip, null, null, null), null, null);
            addDraft(drafts, null, EventType.PAYMENT_SUCCEEDED, t2, accId,
                    idMap(newDevice, card, ip, null, null, null), randomAmount(rng, 500, 3_000), null);

            Map<String, List<String>> devices = Map.of(EntityType.DEVICE.requestKey(), List.of(oldDevice, newDevice));
            hardNegatives.add(new GeneratedHardNegative(
                    groupId, HardNegativeType.DEVICE_REPLACEMENT, List.of(accId), devices, t1));
        }
    }

    private void injectFraudRing(
            Random rng,
            String tag,
            String ringId,
            RingSpec spec,
            Instant baseTime,
            long windowSeconds,
            List<DraftEvent> drafts,
            List<DraftRing> draftRings
    ) {
        FraudPattern pattern = spec.pattern();
        int ringSize = spec.resolvedRingSize();
        int devCount = spec.resolvedSharedDevices();
        int cardCount = spec.resolvedSharedCards();

        List<String> devices = new ArrayList<>(devCount);
        for (int i = 1; i <= devCount; i++) {
            devices.add(String.format("dev_%s_%s_d%02d", tag, ringId, i));
        }
        List<String> cards = new ArrayList<>(cardCount);
        for (int i = 1; i <= cardCount; i++) {
            cards.add(String.format("card_%s_%s_c%02d", tag, ringId, i));
        }
        List<String> proxyIps = List.of(
                String.format("203.0.113.200.%s", ringId),
                String.format("203.0.113.201.%s", ringId)
        );
        List<String> sharedPhones = List.of(
                String.format("+919900%s01", ringId.replaceAll("\\D", "")),
                String.format("+919900%s02", ringId.replaceAll("\\D", ""))
        );

        List<String> accountIds = new ArrayList<>(ringSize);
        long burstStartOffset = Math.min(windowSeconds / 4, 300L);
        long burstSpanSeconds = Math.min(Math.max(120L, windowSeconds / 2), 2_400L); // <= 40m burst for farm

        for (int m = 0; m < ringSize; m++) {
            String accId = String.format("acc_%s_%s_m%03d", tag, ringId, m + 1);
            accountIds.add(accId);
            String email = String.format("%s.m%03d.%s@dropmail.example", ringId, m + 1, tag);
            String proxyIp = proxyIps.get(m % proxyIps.size());

            switch (pattern) {
                case ACCOUNT_FARM -> {
                    String dev = devices.get(m % devices.size());
                    String card = cards.get(m % cards.size());
                    String phone = sharedPhones.get(m % sharedPhones.size());

                    Instant signupAt = baseTime.plusSeconds(burstStartOffset + nextLong(rng, 0, burstSpanSeconds));
                    addDraft(drafts, ringId, EventType.ACCOUNT_CREATED, signupAt, accId,
                            idMap(dev, null, proxyIp, email, phone, null), null, null);

                    Instant loginAt = signupAt.plusSeconds(5 + rng.nextInt(45));
                    addDraft(drafts, ringId, EventType.LOGIN_SUCCEEDED, loginAt, accId,
                            idMap(dev, null, proxyIp, email, phone, null), null, null);

                    Instant payAt = loginAt.plusSeconds(10 + rng.nextInt(90));
                    int paySeq = addDraft(drafts, ringId, EventType.PAYMENT_SUCCEEDED, payAt, accId,
                            idMap(dev, card, proxyIp, email, phone, null),
                            randomAmount(rng, 1_800, 9_500), null);

                    if (m % 6 == 0) {
                        addDraft(drafts, ringId, EventType.CHARGEBACK_REPORTED, payAt.plusSeconds(120), accId,
                                idMap(dev, card, proxyIp, null, null, null),
                                randomAmount(rng, 1_800, 9_500), paySeq);
                    }
                }
                case CARD_TESTING -> {
                    String dev = devices.get(m % devices.size());
                    Instant signupAt = baseTime.plusSeconds(burstStartOffset + nextLong(rng, 0, 300));
                    addDraft(drafts, ringId, EventType.ACCOUNT_CREATED, signupAt, accId,
                            idMap(dev, null, proxyIp, email, null, null), null, null);

                    // Rapid micro-payments cycling across the pool of stolen cards
                    for (int attempt = 0; attempt < 4; attempt++) {
                        String testedCard = cards.get((m + attempt) % cards.size());
                        Instant attemptAt = signupAt.plusSeconds(15L * (attempt + 1) + rng.nextInt(10));
                        EventType outcome = attempt < 3 ? EventType.PAYMENT_ATTEMPTED : EventType.PAYMENT_SUCCEEDED;
                        addDraft(drafts, ringId, outcome, attemptAt, accId,
                                idMap(dev, testedCard, proxyIp, email, null, null),
                                randomAmount(rng, 10, 85), null);
                    }
                }
                case MULE_NETWORK -> {
                    // Chain topology: account m shares bridge device with (m-1) and bridge card/phone with (m+1)
                    String leftDevice = String.format("dev_%s_%s_chain%03d", tag, ringId, m / 2);
                    String rightPhone = String.format("+919888%s%03d", ringId.replaceAll("\\D", ""), (m + 1) / 2);
                    String card = cards.get(m % cards.size());

                    Instant signupAt = baseTime.minus(Duration.ofHours(6)).plusSeconds(m * 180L);
                    addDraft(drafts, ringId, EventType.ACCOUNT_CREATED, signupAt, accId,
                            idMap(leftDevice, null, proxyIp, email, rightPhone, null), null, null);

                    Instant transferAt = baseTime.plusSeconds(burstStartOffset + (m * 25L));
                    addDraft(drafts, ringId, EventType.PAYMENT_SUCCEEDED, transferAt, accId,
                            idMap(leftDevice, card, proxyIp, email, rightPhone, null),
                            randomAmount(rng, 12_000, 45_000), null);
                }
                case SLOW_BURN_RING -> {
                    String dev = devices.get(m % devices.size());
                    String card = cards.get(m % cards.size());
                    // Signups spread over 5 days before the active window to evade creation_burst
                    Instant oldSignup = baseTime.minus(Duration.ofDays(5))
                            .plusSeconds((long) m * (5 * 86_400L / Math.max(1, ringSize)));
                    addDraft(drafts, ringId, EventType.ACCOUNT_CREATED, oldSignup, accId,
                            idMap(dev, null, proxyIp, email, null, null), null, null);

                    Instant cashoutAt = baseTime.plusSeconds(burstStartOffset + nextLong(rng, 0, windowSeconds / 2));
                    addDraft(drafts, ringId, EventType.PAYMENT_SUCCEEDED, cashoutAt, accId,
                            idMap(dev, card, proxyIp, email, null, null),
                            randomAmount(rng, 4_000, 15_000), null);
                }
            }
        }

        Map<String, List<String>> sharedIds = new LinkedHashMap<>();
        sharedIds.put(EntityType.DEVICE.requestKey(), List.copyOf(devices));
        sharedIds.put(EntityType.CARD.requestKey(), List.copyOf(cards));
        sharedIds.put(EntityType.IP.requestKey(), proxyIps);

        draftRings.add(new DraftRing(ringId, pattern, List.copyOf(accountIds), sharedIds));
    }

    private static int addDraft(
            List<DraftEvent> drafts,
            String ringId,
            EventType type,
            Instant occurredAt,
            String accountId,
            Map<String, String> identifiers,
            BigDecimal amount,
            Integer relatedSequenceOrder
    ) {
        int seq = drafts.size() + 1;
        String currency = amount != null ? CURRENCY_INR : null;
        drafts.add(new DraftEvent(
                seq, ringId, type, occurredAt, accountId, identifiers, amount, currency, relatedSequenceOrder));
        return seq;
    }

    private static Map<String, String> idMap(
            String device,
            String card,
            String ip,
            String email,
            String phone,
            String address
    ) {
        Map<String, String> map = new LinkedHashMap<>(6);
        if (device != null) map.put(EntityType.DEVICE.requestKey(), device);
        if (card != null) map.put(EntityType.CARD.requestKey(), card);
        if (ip != null) map.put(EntityType.IP.requestKey(), ip);
        if (email != null) map.put(EntityType.EMAIL.requestKey(), email);
        if (phone != null) map.put(EntityType.PHONE.requestKey(), phone);
        if (address != null) map.put(EntityType.ADDRESS.requestKey(), address);
        return Map.copyOf(map);
    }

    private static BigDecimal randomAmount(Random rng, int minInr, int maxInr) {
        double raw = minInr + (rng.nextDouble() * (maxInr - minInr));
        return BigDecimal.valueOf(raw).setScale(2, RoundingMode.HALF_UP);
    }

    private static long nextLong(Random rng, long minInclusive, long maxExclusive) {
        if (maxExclusive <= minInclusive) {
            return minInclusive;
        }
        return minInclusive + (Math.abs(rng.nextLong()) % (maxExclusive - minInclusive));
    }

    private static String sanitizeTag(String scenarioId) {
        String cleaned = scenarioId.replaceAll("[^A-Za-z0-9]", "");
        if (cleaned.isEmpty()) {
            return "sim";
        }
        return cleaned.length() <= 10 ? cleaned : cleaned.substring(0, 10);
    }

    private record DraftEvent(
            int sequenceOrder,
            String ringId,
            EventType type,
            Instant occurredAt,
            String accountId,
            Map<String, String> identifiers,
            BigDecimal amount,
            String currency,
            Integer relatedSequenceOrder
    ) {}

    private record DraftRing(
            String ringId,
            FraudPattern pattern,
            List<String> accountIds,
            Map<String, List<String>> sharedIdentifiers
    ) {}

    private record RingWindowTracker(
            Instant firstAt,
            Instant lastAt,
            String lastEventId
    ) {}
}

