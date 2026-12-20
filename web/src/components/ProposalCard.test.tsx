import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { Proposal } from '../api/types';
import { ProposalCard } from './ProposalCard';

const proposal: Proposal = {
  id: 'p1',
  type: 'COMPETENCY',
  ordinal: 1,
  status: 'PENDING',
  payload: { code: '2 МОВ 1.1', nodePath: ['Слухання'], statement: 'сприймає мовлення', grade: 2 },
  sourcePage: 3,
  sourceQuote: 'сприймає мовлення',
  quoteVerified: false,
  confidence: 0.91,
  issues: ['QUOTE_NOT_FOUND'],
  version: 0,
};

describe('ProposalCard', () => {
  it('shows the proposal with its checks in Ukrainian', () => {
    render(
      <ProposalCard
        proposal={proposal}
        selected={false}
        busy={false}
        onSelect={vi.fn()}
        onApprove={vi.fn()}
        onReject={vi.fn()}
        onEdit={vi.fn()}
      />,
    );
    expect(screen.getByText(/сприймає мовлення/)).toBeInTheDocument();
    expect(screen.getByText('Впевненість 91%')).toBeInTheDocument();
    expect(screen.getByText('цитату не знайдено')).toBeInTheDocument();
    expect(screen.getByText('Цитату не знайдено — перевірте за сторінкою')).toBeInTheDocument();
  });

  it('edits the statement and node path', async () => {
    const onEdit = vi.fn();
    render(
      <ProposalCard
        proposal={proposal}
        selected
        busy={false}
        onSelect={vi.fn()}
        onApprove={vi.fn()}
        onReject={vi.fn()}
        onEdit={onEdit}
      />,
    );
    await userEvent.click(screen.getByRole('button', { name: 'Редагувати' }));
    const statement = screen.getByLabelText('Результат навчання');
    await userEvent.clear(statement);
    await userEvent.type(statement, 'уважно слухає');
    const path = screen.getByLabelText('Розділ / тема (через « / »)');
    await userEvent.clear(path);
    await userEvent.type(path, 'Мовлення / Слухання');
    await userEvent.click(screen.getByRole('button', { name: 'Зберегти' }));
    expect(onEdit).toHaveBeenCalledWith({
      code: '2 МОВ 1.1',
      nodePath: ['Мовлення', 'Слухання'],
      statement: 'уважно слухає',
      grade: 2,
    });
  });

  it('approves without selecting twice', async () => {
    const onApprove = vi.fn();
    const onSelect = vi.fn();
    render(
      <ProposalCard
        proposal={proposal}
        selected={false}
        busy={false}
        onSelect={onSelect}
        onApprove={onApprove}
        onReject={vi.fn()}
        onEdit={vi.fn()}
      />,
    );
    await userEvent.click(screen.getByRole('button', { name: 'Схвалити' }));
    expect(onApprove).toHaveBeenCalledOnce();
    expect(onSelect).not.toHaveBeenCalled();
  });
});
