package com.devgenome.service;

import com.devgenome.entity.GitRepository;
import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Builds a downloadable PDF version of a repository's DNA profile — the
 * same data shown on the in-app RepoDetail page, formatted for printing
 * or submission.
 */
@Service
public class ReportPdfService {

    private static final Font TITLE_FONT = new Font(Font.HELVETICA, 22, Font.BOLD, new Color(80, 60, 200));
    private static final Font SUBTITLE_FONT = new Font(Font.HELVETICA, 12, Font.NORMAL, Color.GRAY);
    private static final Font SECTION_FONT = new Font(Font.HELVETICA, 15, Font.BOLD, Color.DARK_GRAY);
    private static final Font LABEL_FONT = new Font(Font.HELVETICA, 11, Font.BOLD, Color.BLACK);
    private static final Font BODY_FONT = new Font(Font.HELVETICA, 10, Font.NORMAL, Color.DARK_GRAY);
    private static final Font SCORE_FONT = new Font(Font.HELVETICA, 14, Font.BOLD, new Color(80, 60, 200));

    public record CommitStatsForReport(int totalCommits, Instant firstCommitDate, Instant lastCommitDate, int distinctAuthorCount) {}
    public record CloneMatchForReport(String matchedRepoName, double similarityScore) {}

    public byte[] generate(GitRepository repo, CommitStatsForReport stats, List<CloneMatchForReport> cloneMatches) throws DocumentException {
        Document document = new Document(PageSize.A4, 50, 50, 50, 50);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, out);

        document.open();

        // --- Header ---
        Paragraph title = new Paragraph("DevGenome — Developer DNA Report", TITLE_FONT);
        title.setSpacingAfter(4);
        document.add(title);

        Paragraph repoName = new Paragraph(repo.getFullName(), SUBTITLE_FONT);
        repoName.setSpacingAfter(2);
        document.add(repoName);

        String generatedOn = DateTimeFormatter.ofPattern("MMMM d, yyyy")
                .withZone(ZoneOffset.UTC)
                .format(Instant.now());
        Paragraph generated = new Paragraph("Generated on " + generatedOn, BODY_FONT);
        generated.setSpacingAfter(20);
        document.add(generated);

        // --- DNA summary ---
        document.add(sectionHeader("Developer Profile"));
        PdfPTable summaryTable = new PdfPTable(2);
        summaryTable.setWidthPercentage(100);
        summaryTable.setSpacingAfter(20);
        addSummaryRow(summaryTable, "Personality Archetype", nullSafe(repo.getPersonalityType()));
        addSummaryRow(summaryTable, "Suggested Career Path", nullSafe(repo.getCareerPathSuggestion()));
        addSummaryRow(summaryTable, "Primary Language", nullSafe(repo.getPrimaryLanguage()));
        document.add(summaryTable);

        // --- Score breakdown ---
        document.add(sectionHeader("Score Breakdown"));
        PdfPTable scoreTable = new PdfPTable(new float[]{3, 1, 5});
        scoreTable.setWidthPercentage(100);
        scoreTable.setSpacingAfter(20);
        addScoreHeaderRow(scoreTable);
        addScoreRow(scoreTable, "Coding Consistency", repo.getConsistencyScore(),
                "How regularly commits happen over time.");
        addScoreRow(scoreTable, "Code Quality", repo.getCodeQualityScore(),
                "Comment density, line length, and function-length analysis.");
        addScoreRow(scoreTable, "Testing Discipline", repo.getTestingDisciplineScore(),
                "Ratio of test files to source files.");
        addScoreRow(scoreTable, "Refactoring Behavior", repo.getRefactoringScore(),
                "Frequency of refactor-related commit messages.");
        document.add(scoreTable);

        if (repo.isSuspiciousCommitPattern()) {
            Paragraph warning = new Paragraph(
                    "⚠ Suspicious commit pattern detected: very few commits relative to repository size. " +
                    "This is a signal worth reviewing, not a confirmed finding on its own.",
                    new Font(Font.HELVETICA, 10, Font.ITALIC, new Color(180, 120, 0))
            );
            warning.setSpacingAfter(20);
            document.add(warning);
        }

        // --- Commit history ---
        if (stats != null) {
            document.add(sectionHeader("Commit History"));
            PdfPTable statsTable = new PdfPTable(4);
            statsTable.setWidthPercentage(100);
            statsTable.setSpacingAfter(20);
            addSummaryRow(statsTable, "Total Commits", String.valueOf(stats.totalCommits()));
            addSummaryRow(statsTable, "Contributors", String.valueOf(stats.distinctAuthorCount()));
            addSummaryRow(statsTable, "First Commit", formatDate(stats.firstCommitDate()));
            addSummaryRow(statsTable, "Last Commit", formatDate(stats.lastCommitDate()));
            document.add(statsTable);
        }

        // --- Clone / similarity check ---
        document.add(sectionHeader("Code Originality Check"));
        if (cloneMatches == null || cloneMatches.isEmpty()) {
            document.add(new Paragraph(
                    "No significant similarity detected against other repositories currently in the system.",
                    BODY_FONT
            ));
        } else {
            PdfPTable cloneTable = new PdfPTable(new float[]{4, 2});
            cloneTable.setWidthPercentage(100);
            cloneTable.addCell(headerCell("Compared Repository"));
            cloneTable.addCell(headerCell("Similarity"));
            for (CloneMatchForReport match : cloneMatches) {
                cloneTable.addCell(bodyCell(match.matchedRepoName()));
                cloneTable.addCell(bodyCell(String.format("%.1f%%", match.similarityScore())));
            }
            document.add(cloneTable);
            Paragraph note = new Paragraph(
                    "Similarity is based on token-level structural comparison of source files. " +
                    "This flags repositories worth a closer manual look — it is not, on its own, proof of copying.",
                    new Font(Font.HELVETICA, 9, Font.ITALIC, Color.GRAY)
            );
            note.setSpacingBefore(6);
            document.add(note);
        }

        document.close();
        return out.toByteArray();
    }

    private Paragraph sectionHeader(String text) {
        Paragraph p = new Paragraph(text, SECTION_FONT);
        p.setSpacingBefore(10);
        p.setSpacingAfter(8);
        return p;
    }

    private void addSummaryRow(PdfPTable table, String label, String value) {
        table.addCell(labelCell(label));
        table.addCell(bodyCell(value));
    }

    private void addScoreHeaderRow(PdfPTable table) {
        table.addCell(headerCell("Metric"));
        table.addCell(headerCell("Score"));
        table.addCell(headerCell("What it measures"));
    }

    private void addScoreRow(PdfPTable table, String label, Double score, String description) {
        table.addCell(labelCell(label));
        PdfPCell scoreCell = new PdfPCell(new Phrase(score != null ? String.valueOf(score) : "—", SCORE_FONT));
        scoreCell.setBorderColor(Color.LIGHT_GRAY);
        scoreCell.setPadding(6);
        table.addCell(scoreCell);
        table.addCell(bodyCell(description));
    }

    private PdfPCell labelCell(String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text, LABEL_FONT));
        cell.setBorderColor(Color.LIGHT_GRAY);
        cell.setPadding(6);
        return cell;
    }

    private PdfPCell bodyCell(String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text, BODY_FONT));
        cell.setBorderColor(Color.LIGHT_GRAY);
        cell.setPadding(6);
        return cell;
    }

    private PdfPCell headerCell(String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text, new Font(Font.HELVETICA, 10, Font.BOLD, Color.WHITE)));
        cell.setBackgroundColor(new Color(80, 60, 200));
        cell.setPadding(6);
        return cell;
    }

    private String nullSafe(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    private String formatDate(Instant instant) {
        if (instant == null) return "—";
        return DateTimeFormatter.ofPattern("MMM d, yyyy").withZone(ZoneOffset.UTC).format(instant);
    }

    /**
     * Builds the aggregate "Overall Developer DNA Report" — one combined
     * profile across every analyzed repo, plus the per-repo breakdown that
     * shows how each individual repo contributed to the overall verdict.
     */
    public byte[] generateOverallReport(String githubUsername, com.devgenome.service.OverallProfileService.OverallProfile profile) throws DocumentException {
        Document document = new Document(PageSize.A4, 50, 50, 50, 50);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, out);
        document.open();

        Paragraph title = new Paragraph("DevGenome — Overall Developer DNA Report", TITLE_FONT);
        title.setSpacingAfter(4);
        document.add(title);

        Paragraph subtitle = new Paragraph(githubUsername + " — across " + profile.totalReposAnalyzed() + " analyzed repositories", SUBTITLE_FONT);
        subtitle.setSpacingAfter(2);
        document.add(subtitle);

        String generatedOn = DateTimeFormatter.ofPattern("MMMM d, yyyy").withZone(ZoneOffset.UTC).format(Instant.now());
        Paragraph generated = new Paragraph("Generated on " + generatedOn, BODY_FONT);
        generated.setSpacingAfter(20);
        document.add(generated);

        document.add(sectionHeader("Overall Developer Profile"));
        PdfPTable summaryTable = new PdfPTable(2);
        summaryTable.setWidthPercentage(100);
        summaryTable.setSpacingAfter(10);
        addSummaryRow(summaryTable, "Overall Personality Archetype", nullSafe(profile.overallPersonalityType()));
        addSummaryRow(summaryTable, "Overall Suggested Career Path", nullSafe(profile.overallCareerPath()));
        document.add(summaryTable);

        Paragraph note = new Paragraph(
                "The archetype above is derived from your average scores across all analyzed repos. " +
                "The career path is the most frequently suggested path among them.",
                new Font(Font.HELVETICA, 9, Font.ITALIC, Color.GRAY)
        );
        note.setSpacingAfter(20);
        document.add(note);

        document.add(sectionHeader("Average Score Breakdown"));
        PdfPTable scoreTable = new PdfPTable(2);
        scoreTable.setWidthPercentage(100);
        scoreTable.setSpacingAfter(20);
        addScoreOnlyRow(scoreTable, "Coding Consistency", profile.averageConsistencyScore());
        addScoreOnlyRow(scoreTable, "Code Quality", profile.averageCodeQualityScore());
        addScoreOnlyRow(scoreTable, "Testing Discipline", profile.averageTestingDisciplineScore());
        addScoreOnlyRow(scoreTable, "Refactoring Behavior", profile.averageRefactoringScore());
        addScoreOnlyRow(scoreTable, "Tech Stack Diversity", profile.techStackDiversityScore());
        document.add(scoreTable);

        document.add(sectionHeader("Per-Repository Breakdown"));
        PdfPTable repoTable = new PdfPTable(new float[]{3, 2, 2});
        repoTable.setWidthPercentage(100);
        repoTable.addCell(headerCell("Repository"));
        repoTable.addCell(headerCell("Archetype"));
        repoTable.addCell(headerCell("Career Path"));
        for (com.devgenome.service.OverallProfileService.RepoSummary r : profile.perRepoBreakdown()) {
            repoTable.addCell(bodyCell(r.fullName()));
            repoTable.addCell(bodyCell(nullSafe(r.personalityType())));
            repoTable.addCell(bodyCell(nullSafe(r.careerPathSuggestion())));
        }
        document.add(repoTable);

        document.close();
        return out.toByteArray();
    }

    private void addScoreOnlyRow(PdfPTable table, String label, double score) {
        table.addCell(labelCell(label));
        PdfPCell cell = new PdfPCell(new Phrase(String.valueOf(score), SCORE_FONT));
        cell.setBorderColor(Color.LIGHT_GRAY);
        cell.setPadding(6);
        table.addCell(cell);
    }
}
