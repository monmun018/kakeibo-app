import { createContext, useContext, useState, useCallback, ReactNode } from "react";
import {
  Account, Category, Transaction, BudgetItem,
  ALL_CATEGORIES, ACCOUNTS, INITIAL_TRANSACTIONS, INITIAL_BUDGETS,
} from "../data/mockData";

interface AppCtx {
  accounts: Account[];
  categories: Category[];
  transactions: Transaction[];
  budgets: BudgetItem[];
  addTransaction: (t: Omit<Transaction,"id">) => void;
  deleteTransaction: (id: string) => void;
  addAccount: (a: Omit<Account,"id">) => void;
  deleteAccount: (id: string) => void;
  addCategory: (c: Omit<Category,"id">) => void;
  deleteCategory: (id: string) => void;
  setBudget: (categoryId: string, limit: number) => void;
  removeBudget: (categoryId: string) => void;
}

const Ctx = createContext<AppCtx | null>(null);

export function AppProvider({ children }: { children: ReactNode }) {
  const [accounts, setAccounts] = useState<Account[]>(ACCOUNTS);
  const [categories, setCategories] = useState<Category[]>(ALL_CATEGORIES);
  const [transactions, setTransactions] = useState<Transaction[]>(INITIAL_TRANSACTIONS);
  const [budgets, setBudgets] = useState<BudgetItem[]>(INITIAL_BUDGETS);

  const addTransaction = useCallback((data: Omit<Transaction,"id">) => {
    const id = `t${Date.now()}`;
    setTransactions(p => [{ ...data, id }, ...p]);
    setAccounts(p => p.map(acc => {
      if (acc.id === data.accountId) {
        const delta = data.type === "expense" ? -data.amount : data.type === "income" ? data.amount : -data.amount;
        return { ...acc, balance: acc.balance + delta };
      }
      if (data.toAccountId && acc.id === data.toAccountId) {
        return { ...acc, balance: acc.balance + data.amount };
      }
      return acc;
    }));
  }, []);

  const deleteTransaction = useCallback((id: string) => {
    setTransactions(p => p.filter(t => t.id !== id));
  }, []);

  const addAccount = useCallback((data: Omit<Account,"id">) => {
    setAccounts(p => [...p, { ...data, id: `a${Date.now()}` }]);
  }, []);

  const deleteAccount = useCallback((id: string) => {
    setAccounts(p => p.filter(a => a.id !== id));
  }, []);

  const addCategory = useCallback((data: Omit<Category,"id">) => {
    setCategories(p => [...p, { ...data, id: `c${Date.now()}` }]);
  }, []);

  const deleteCategory = useCallback((id: string) => {
    setCategories(p => p.filter(c => c.id !== id));
  }, []);

  const setBudget = useCallback((categoryId: string, limit: number) => {
    setBudgets(p => {
      const exists = p.find(b => b.categoryId === categoryId);
      if (exists) return p.map(b => b.categoryId === categoryId ? { ...b, limit } : b);
      return [...p, { categoryId, limit }];
    });
  }, []);

  const removeBudget = useCallback((categoryId: string) => {
    setBudgets(p => p.filter(b => b.categoryId !== categoryId));
  }, []);

  return (
    <Ctx.Provider value={{
      accounts, categories, transactions, budgets,
      addTransaction, deleteTransaction, addAccount, deleteAccount,
      addCategory, deleteCategory, setBudget, removeBudget,
    }}>
      {children}
    </Ctx.Provider>
  );
}

export function useApp() {
  const ctx = useContext(Ctx);
  if (!ctx) throw new Error("useApp must be used within AppProvider");
  return ctx;
}

// Helper hooks
export function useTxForMonth(year: number, month: number) {
  const { transactions } = useApp();
  return transactions.filter(t => {
    const d = new Date(t.date);
    return d.getFullYear() === year && d.getMonth() + 1 === month;
  });
}
