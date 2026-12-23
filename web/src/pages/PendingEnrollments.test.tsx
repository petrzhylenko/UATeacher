import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { client, type Schemas } from '../api/client';
import { PendingEnrollments } from './PendingEnrollments';

const ok = (data: unknown) =>
  Promise.resolve({ data, response: new Response(null, { status: 200 }) }) as never;

const student = (
  enrollments: Schemas['StudentEnrollmentResponse'][],
): Schemas['HouseholdStudentResponse'][] => [{ studentId: 's1', firstName: 'Олеся', grade: 4, enrollments }];
const pending: Schemas['StudentEnrollmentResponse'] = {
  enrollmentId: 'e1',
  subjectCode: 'UKR_LANGUAGE',
  subjectName: 'Українська мова',
  grade: 4,
  status: 'PENDING_CURRICULUM',
  curriculumOptions: [{ curriculumVersionId: 'v1', curriculumName: 'Типова програма', editionLabel: '2022' }],
  textbookOptions: [{ documentId: 'd1', title: 'Українська мова 4' }],
};

describe('PendingEnrollments', () => {
  afterEach(() => vi.restoreAllMocks());

  it('starts a pending subject with the chosen curriculum and textbook', async () => {
    const get = vi
      .spyOn(client, 'GET')
      .mockImplementationOnce(() => ok(student([pending])))
      .mockImplementation(() =>
        ok(student([{ ...pending, status: 'ACTIVE', curriculumOptions: [], textbookOptions: [] }])),
      );
    const post = vi.spyOn(client, 'POST').mockImplementation(() => ok({ ...pending, status: 'ACTIVE' }));
    render(<PendingEnrollments />);

    expect(await screen.findByText('можна розпочати')).toBeTruthy();
    await userEvent.selectOptions(screen.getByLabelText('Підручник'), 'd1');
    await userEvent.click(screen.getByRole('button', { name: 'Розпочати' }));

    expect(post).toHaveBeenCalledWith('/enrollments/{id}/start', {
      params: { path: { id: 'e1' } },
      body: { curriculumVersionId: 'v1', textbookDocumentId: 'd1' },
    });
    expect(get).toHaveBeenCalledTimes(2);
    expect(screen.queryByText('можна розпочати')).toBeNull();
  });

  it('says what is missing while no curriculum covers the subject, and shows nothing without pending subjects', async () => {
    vi.spyOn(client, 'GET').mockImplementationOnce(() =>
      ok(student([{ ...pending, curriculumOptions: [] }])),
    );
    const { unmount } = render(<PendingEnrollments />);
    expect(await screen.findByText(/ще немає активної програми/)).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Розпочати' })).toBeNull();
    unmount();

    vi.spyOn(client, 'GET').mockImplementationOnce(() =>
      ok(student([{ ...pending, status: 'ACTIVE', curriculumOptions: [], textbookOptions: [] }])),
    );
    const { container } = render(<PendingEnrollments />);
    await new Promise((r) => setTimeout(r, 0));
    expect(container.textContent).toBe('');
  });
});
