import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router';
import { client } from '../api/client';
import type { CompetencyView, CurriculumVersion } from '../api/types';
import { CurriculumVersionPage } from './CurriculumVersionPage';

const competency = (id: string, code: string, statement: string): CompetencyView => ({
  id,
  code,
  statement,
  grade: 4,
  status: 'DRAFT',
  sourceDocumentVersionId: 'dv',
  sourcePage: 12,
  sourceQuote: 'цитата',
});

function version(editable: boolean): CurriculumVersion {
  return {
    id: 'v1',
    curriculumId: 'c1',
    curriculumName: 'Мова',
    editionLabel: '2026',
    status: editable ? 'DRAFT' : 'ACTIVE',
    version: 3,
    editable,
    subjects: [
      {
        id: 'cs1',
        subjectId: 's1',
        subjectCode: 'UKR_LANGUAGE',
        subjectName: 'Українська мова',
        gradeFrom: 4,
        gradeTo: 4,
        nodes: [
          {
            id: 'n1',
            nodeType: 'SECTION',
            title: 'Звуки',
            ordinal: 1,
            children: [],
            competencies: [
              competency('k1', 'UKR-4-1', 'Розрізняє звуки'),
              competency('k2', 'UKR-4-2', 'Ділить на склади'),
            ],
          },
          { id: 'n2', nodeType: 'SECTION', title: 'Речення', ordinal: 2, children: [], competencies: [] },
        ],
      },
    ],
    dependencies: [
      { id: 'd1', competencyId: 'k2', prerequisiteId: 'k1', strength: 'REQUIRED', origin: 'PARENT_MANUAL' },
    ],
  };
}

const ok = (data?: unknown) =>
  Promise.resolve({
    data,
    response: new Response(null, { status: data === undefined ? 204 : 200 }),
  }) as never;

function stubGet(editable: boolean) {
  return vi.spyOn(client, 'GET').mockImplementation(((path: string) => {
    if (path === '/curriculum-versions/{id}') return ok(version(editable));
    return ok([]); // documents, subjects
  }) as never);
}

function renderPage() {
  render(
    <MemoryRouter initialEntries={['/curriculum-versions/v1']}>
      <Routes>
        <Route path="/curriculum-versions/:id" element={<CurriculumVersionPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('CurriculumVersionPage', () => {
  afterEach(() => vi.restoreAllMocks());

  it('shows a non-editable version without edit controls', async () => {
    stubGet(false);
    renderPage();
    expect(await screen.findByText('Звуки')).toBeInTheDocument();
    expect(screen.getByText(/Цю версію змінювати не можна/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Перейменувати' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Активувати версію' })).not.toBeInTheDocument();
    // prerequisites are shown read-only too
    expect(within(screen.getAllByTestId('competency')[1]!).getByText('UKR-4-1')).toBeInTheDocument();
  });

  it('moves a node down and reloads', async () => {
    const get = stubGet(true);
    const post = vi.spyOn(client, 'POST').mockImplementation(() => ok());
    renderPage();
    const first = (await screen.findAllByTestId('node'))[0]!;
    expect(within(first).getByRole('button', { name: 'Вище' })).toBeDisabled();
    await userEvent.click(within(first).getByRole('button', { name: 'Нижче' }));
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/curriculum-nodes/{id}/move', {
        params: { path: { id: 'n1' } },
        body: { direction: 'DOWN' },
      }),
    );
    await waitFor(() =>
      expect(
        (get.mock.calls as unknown as [string][]).filter(([p]) => p === '/curriculum-versions/{id}').length,
      ).toBeGreaterThan(1),
    );
  });

  it('deletes only empty nodes, after an inline confirmation', async () => {
    stubGet(true);
    const del = vi.spyOn(client, 'DELETE').mockImplementation(() => ok());
    renderPage();
    const [withContent, empty] = await screen.findAllByTestId('node');
    expect(within(withContent!).getAllByRole('button', { name: 'Видалити' })[0]).toBeDisabled();
    await userEvent.click(within(empty!).getByRole('button', { name: 'Видалити' }));
    expect(del).not.toHaveBeenCalled();
    await userEvent.click(within(empty!).getByRole('button', { name: 'Так' }));
    await waitFor(() =>
      expect(del).toHaveBeenCalledWith('/curriculum-nodes/{id}', { params: { path: { id: 'n2' } } }),
    );
  });

  it('edits a competency and shows a translated conflict', async () => {
    stubGet(true);
    const patch = vi.spyOn(client, 'PATCH').mockImplementation(
      () =>
        Promise.resolve({
          error: { status: 409, code: 'COMPETENCY_CODE_EXISTS' },
          response: new Response(null, { status: 409 }),
        }) as never,
    );
    renderPage();
    const item = (await screen.findAllByTestId('competency'))[0]!;
    await userEvent.click(within(item).getByRole('button', { name: 'Змінити' }));
    const code = within(item).getByLabelText('Код');
    await userEvent.clear(code);
    await userEvent.type(code, 'UKR-4-2');
    await userEvent.click(within(item).getByRole('button', { name: 'Зберегти' }));
    expect(patch).toHaveBeenCalledWith('/competencies/{id}', {
      params: { path: { id: 'k1' } },
      body: { code: 'UKR-4-2', statement: 'Розрізняє звуки', grade: 4 },
    });
    expect(await within(item).findByRole('alert')).toHaveTextContent(/.+/);
    expect(within(item).getByRole('alert')).not.toHaveTextContent('Щось пішло не так');
  });

  it('adds a prerequisite from the other competencies only', async () => {
    stubGet(true);
    const post = vi.spyOn(client, 'POST').mockImplementation(() => ok({ id: 'd2' }));
    renderPage();
    const first = (await screen.findAllByTestId('competency'))[0]!;
    await userEvent.click(within(first).getByRole('button', { name: 'Додати попередній результат' }));
    const select = within(first).getByLabelText('Попередній результат');
    const options = within(select)
      .getAllByRole('option')
      .map((o) => o.textContent);
    expect(options.some((o) => o?.startsWith('UKR-4-1'))).toBe(false);
    await userEvent.selectOptions(select, 'k2');
    await userEvent.click(within(first).getByRole('button', { name: 'Додати' }));
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/competencies/{id}/dependencies', {
        params: { path: { id: 'k1' } },
        body: { prerequisiteId: 'k2', strength: 'REQUIRED' },
      }),
    );
  });
});
