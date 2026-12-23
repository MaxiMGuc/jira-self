package com.defectflow.testsuite;

import com.defectflow.project.Project;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.security.AccessService;
import com.defectflow.security.ConflictException;
import com.defectflow.security.CurrentUserService;
import com.defectflow.security.NotFoundException;
import com.defectflow.testcase.TestCase;
import com.defectflow.testcase.repository.TestCaseRepository;
import com.defectflow.testrun.repository.TestRunRepository;
import com.defectflow.testsuite.TestSuiteDtos.TestSuiteResponse;
import com.defectflow.testsuite.repository.TestSuiteCaseRepository;
import com.defectflow.testsuite.repository.TestSuiteRepository;
import com.defectflow.user.User;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@Transactional
public class TestSuiteService {

    private static final long FIRST_CODE_NUMBER = 1001;

    private final TestSuiteRepository suiteRepository;
    private final TestSuiteCaseRepository suiteCaseRepository;
    private final TestCaseRepository testCaseRepository;
    private final TestRunRepository testRunRepository;
    private final ProjectRepository projectRepository;
    private final CurrentUserService currentUserService;
    private final AccessService accessService;
    private final EntityManager entityManager;

    public TestSuiteService(
            TestSuiteRepository suiteRepository,
            TestSuiteCaseRepository suiteCaseRepository,
            TestCaseRepository testCaseRepository,
            TestRunRepository testRunRepository,
            ProjectRepository projectRepository,
            CurrentUserService currentUserService,
            AccessService accessService,
            EntityManager entityManager
    ) {
        this.suiteRepository = suiteRepository;
        this.suiteCaseRepository = suiteCaseRepository;
        this.testCaseRepository = testCaseRepository;
        this.testRunRepository = testRunRepository;
        this.projectRepository = projectRepository;
        this.currentUserService = currentUserService;
        this.accessService = accessService;
        this.entityManager = entityManager;
    }

    public TestSuite create(String name, String description, Long projectId, List<Long> testCaseIds) {
        User actor = currentUserService.requireUser();
        Project project = requireProject(projectId);
        accessService.requireManageSuites(actor, project);

        TestSuite suite = new TestSuite();
        suite.setCode(generateCode());
        suite.setName(requireName(name));
        suite.setDescription(normalizeDescription(description));
        suite.setProject(project);
        suite.setCreatedBy(actor);
        replaceCases(suite, testCaseIds);
        return persist(suite);
    }

    @Transactional(readOnly = true)
    public List<TestSuite> findVisible(String projectCode) {
        User actor = currentUserService.requireUser();
        List<Long> projectIds = accessService.visibleProjectIds(actor);
        if (projectCode != null && !projectCode.isBlank()) {
            Project project = projectRepository.findByCode(projectCode.trim())
                    .orElseThrow(() -> new NotFoundException("Project was not found."));
            accessService.requireViewProject(actor, project);
            projectIds = List.of(project.getId());
        }
        if (projectIds.isEmpty()) {
            return List.of();
        }
        return suiteRepository.findByProjectIdIn(projectIds);
    }

    @Transactional(readOnly = true)
    public List<TestSuiteResponse> listVisible(String projectCode) {
        List<TestSuite> suites = findVisible(projectCode);
        if (suites.isEmpty()) {
            return List.of();
        }
        List<Long> suiteIds = suites.stream().map(TestSuite::getId).toList();
        Map<Long, List<TestSuiteCase>> membershipsBySuite = new LinkedHashMap<>();
        for (TestSuiteCase membership : suiteCaseRepository.findBySuiteIdInWithTestCase(suiteIds)) {
            membershipsBySuite
                    .computeIfAbsent(membership.getSuite().getId(), ignored -> new ArrayList<>())
                    .add(membership);
        }
        return suites.stream()
                .map(suite -> TestSuiteResponse.from(
                        suite,
                        membershipsBySuite.getOrDefault(suite.getId(), List.of())
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public TestSuite requireVisible(String code) {
        User actor = currentUserService.requireUser();
        TestSuite suite = suiteRepository.findByCodeWithCases(requireCode(code))
                .orElseThrow(() -> new NotFoundException("Test suite was not found."));
        accessService.requireViewProject(actor, suite.getProject());
        return suite;
    }

    public TestSuite update(String code, String name, String description, List<Long> testCaseIds) {
        User actor = currentUserService.requireUser();
        TestSuite suite = requireVisible(code);
        accessService.requireManageSuites(actor, suite.getProject());
        suite.setName(requireName(name));
        suite.setDescription(normalizeDescription(description));
        if (testCaseIds != null) {
            replaceCases(suite, testCaseIds);
        }
        suite.setUpdatedAt(Instant.now());
        return persist(suite);
    }

    public void delete(String code) {
        User actor = currentUserService.requireUser();
        TestSuite suite = requireVisible(code);
        accessService.requireManageSuites(actor, suite.getProject());
        if (testRunRepository.existsBySuiteId(suite.getId())) {
            throw new ConflictException("A test suite with existing runs cannot be deleted.");
        }
        suiteRepository.delete(suite);
        suiteRepository.flush();
    }

    private void replaceCases(TestSuite suite, List<Long> testCaseIds) {
        if (testCaseIds == null || testCaseIds.isEmpty()) {
            suite.getCases().clear();
            return;
        }
        Set<Long> unique = new LinkedHashSet<>(testCaseIds);
        if (unique.size() != testCaseIds.size()) {
            throw new IllegalArgumentException("A test case cannot appear twice in the same suite.");
        }
        List<TestCase> ordered = new ArrayList<>();
        for (Long testCaseId : unique) {
            if (testCaseId == null) {
                throw new IllegalArgumentException("Test case id is required.");
            }
            TestCase testCase = testCaseRepository.findById(testCaseId)
                    .orElseThrow(() -> new NotFoundException("Test case was not found."));
            if (!testCase.getProject().getId().equals(suite.getProject().getId())) {
                throw new IllegalArgumentException("All test cases must belong to the suite project.");
            }
            ordered.add(testCase);
        }
        suite.getCases().clear();
        suiteRepository.flush();
        int position = 1;
        for (TestCase testCase : ordered) {
            TestSuiteCase membership = new TestSuiteCase();
            membership.setSuite(suite);
            membership.setTestCase(testCase);
            membership.setPosition(position++);
            suite.getCases().add(membership);
        }
    }

    private TestSuite persist(TestSuite suite) {
        TestSuite saved = suiteRepository.save(suite);
        suiteRepository.flush();
        entityManager.refresh(saved);
        return suiteRepository.findByCodeWithCases(saved.getCode()).orElse(saved);
    }

    private Project requireProject(Long projectId) {
        if (projectId == null) {
            throw new IllegalArgumentException("Project is required.");
        }
        return projectRepository.findById(projectId)
                .orElseThrow(() -> new NotFoundException("Project was not found."));
    }

    private String generateCode() {
        long nextNumber = FIRST_CODE_NUMBER;
        String code = "TS-" + nextNumber;
        while (suiteRepository.existsByCode(code)) {
            nextNumber++;
            code = "TS-" + nextNumber;
        }
        return code;
    }

    private static String requireCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Test suite code is required.");
        }
        return code.trim();
    }

    private static String requireName(String name) {
        String normalized = name == null ? null : name.trim();
        if (normalized == null || normalized.isEmpty()) {
            throw new IllegalArgumentException("Test suite name is required.");
        }
        if (normalized.length() > 80) {
            throw new IllegalArgumentException("Test suite name must be 80 characters or fewer.");
        }
        return normalized;
    }

    private static String normalizeDescription(String description) {
        if (description == null) {
            return "";
        }
        if (description.length() > 1000) {
            throw new IllegalArgumentException("Description must be 1000 characters or fewer.");
        }
        return description;
    }
}
