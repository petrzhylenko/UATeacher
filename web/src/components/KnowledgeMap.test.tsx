import { fireEvent, render, screen } from '@testing-library/react';
import type { Schemas } from '../api/client';
import { KnowledgeMap } from './KnowledgeMap';

const cell = (over: Partial<Schemas['KnowledgeMapCell']>): Schemas['KnowledgeMapCell'] => ({
  competencyId: 'c1',
  subjectId: 's1',
  subjectName: 'Українська мова',
  code: 'UKR-3-07',
  statement: 'Добирає спільнокореневі слова',
  grade: 3,
  nodeId: 'n1',
  nodeTitle: 'Будова слова',
  nodePath: '1',
  level: 'DEVELOPING',
  decaying: false,
  ...over,
});

describe('KnowledgeMap', () => {
  it('groups competencies by subject and node and explains a level with its evidence', async () => {
    const map: Schemas['KnowledgeMapResponse'] = {
      algorithmVersion: 'v1',
      cells: [cell({}), cell({ competencyId: 'c2', code: 'UKR-3-08', level: 'PROFICIENT', decaying: true })],
    };
    const mastery: Schemas['CompetencyMasteryResponse'] = {
      competencyId: 'c1',
      code: 'UKR-3-07',
      statement: 'Добирає спільнокореневі слова',
      level: 'DEVELOPING',
      decaying: false,
      masteryScore: 0.75,
      confidence: 0.283,
      successCount: 0,
      distinctSuccessDays: 0,
      distinctExerciseTypes: 0,
      reasons: [{ code: 'CONFIDENCE', current: 0.283, needed: 0.5 }],
      evidence: [
        {
          evidenceId: 'e1',
          sourceType: 'TASK_EVALUATION',
          sourceId: 'ev1',
          score: 0.75,
          difficulty: 3,
          independence: 1,
          exerciseType: 'PRACTICE',
          demonstratesUnderstanding: false,
          observedAt: '2026-12-22T10:00:00Z',
          status: 'ACTIVE',
        },
      ],
      history: [],
    };
    const loadMastery = vi.fn(() => Promise.resolve(mastery));
    render(<KnowledgeMap scope="s" loadMap={() => Promise.resolve(map)} loadMastery={loadMastery} />);
    expect(await screen.findByRole('heading', { name: 'Українська мова' })).toBeInTheDocument();
    expect(screen.getByText('Будова слова')).toBeInTheDocument();
    const decaying = screen.getByRole('listitem', { name: 'UKR-3-08 Добре' });
    expect(decaying).toHaveClass('level-PROFICIENT', 'decaying');

    fireEvent.click(screen.getByRole('listitem', { name: 'UKR-3-07 Формується' }));
    expect(loadMastery).toHaveBeenCalledWith('c1');
    expect(await screen.findByText(/упевненість 28%, потрібно 50%/)).toBeInTheDocument();
    expect(screen.getByText(/завдання · 75%/)).toBeInTheDocument();
  });

  it('says when there is nothing to show', async () => {
    render(
      <KnowledgeMap
        scope="s"
        loadMap={() => Promise.resolve({ cells: [] })}
        loadMastery={() => Promise.reject(new Error('unused'))}
      />,
    );
    expect(await screen.findByText('Ще немає предметів із програмою.')).toBeInTheDocument();
  });
});
