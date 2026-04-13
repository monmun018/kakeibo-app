export type TxType = "expense" | "income" | "transfer";
export type AccountType = "cash" | "bank" | "savings" | "credit";

export interface Account {
  id: string; name: string; type: AccountType;
  balance: number; color: string; emoji: string;
  limit?: number; note?: string;
}
export interface Category {
  id: string; name: string; emoji: string; color: string;
  type: "expense" | "income";
}
export interface Transaction {
  id: string; type: TxType; amount: number; date: string;
  note: string; accountId: string; categoryId: string;
  toAccountId?: string;
}
export interface BudgetItem { categoryId: string; limit: number; }

export const C = {
  bgCanvas:"#f6f7f5", bgSubtle:"#eef2ef", bgEmphasis:"#e6ebe8",
  surfaceDefault:"#ffffff", surfaceMuted:"#f7f8f7", surfaceSoft:"#f1f4f2",
  borderSubtle:"#e6e9e6", borderDefault:"#d7dbd8", borderStrong:"#b6bcb8",
  textStrong:"#171a18", textBase:"#404643", textMuted:"#66706a",
  p950:"#0f4d3f", p900:"#12614f", p800:"#17755f", p700:"#1d8c70",
  p600:"#22a281", p500:"#2cb896", p400:"#57c8a9", p300:"#83d8bf",
  p200:"#b2e7d7", p100:"#daf4eb", p50:"#f2fbf8",
  a900:"#7c6815", a700:"#ab9121", a600:"#c7aa27", a500:"#ddbf42",
  a400:"#e6cf6c", a100:"#fbf5df", a50:"#fefcf1",
  e900:"#971d1d", e800:"#b92323", e700:"#d92e2e", e600:"#e34b4b",
  e500:"#ea6767", e400:"#ef8a8a", e200:"#f8cece", e100:"#fce9e9", e50:"#fff7f7",
  s900:"#145226", s800:"#1a6931", s700:"#20803c", s600:"#279948",
  s500:"#31b556", s400:"#57c671", s300:"#84d89a", s100:"#ddf6e2", s50:"#f4fcf6",
  i900:"#1a5098", i700:"#2a75d8", i600:"#468be3", i500:"#67a1eb",
  i100:"#ebf4fe", i50:"#f7fbff",
};

export const ACCOUNTS: Account[] = [
  { id:"a1", name:"Ví tiền mặt", type:"cash", balance:2_500_000, color:"#ddbf42", emoji:"👛" },
  { id:"a2", name:"VCB - Tài khoản chính", type:"bank", balance:45_200_000, color:"#2cb896", emoji:"🏦", note:"0123 **** **** 4567" },
  { id:"a3", name:"Tiết kiệm 6 tháng", type:"savings", balance:120_000_000, color:"#67a1eb", emoji:"🐷", note:"Đáo hạn tháng 8/2026" },
  { id:"a4", name:"Thẻ tín dụng Visa", type:"credit", balance:-5_800_000, color:"#ea6767", emoji:"💳", limit:30_000_000, note:"Đến hạn 25 hàng tháng" },
];

export const EXPENSE_CATEGORIES: Category[] = [
  { id:"ce1", name:"Ăn uống",   emoji:"🍜", color:"#ea6767", type:"expense" },
  { id:"ce2", name:"Di chuyển", emoji:"🚗", color:"#ddbf42", type:"expense" },
  { id:"ce3", name:"Mua sắm",   emoji:"🛍️", color:"#67a1eb", type:"expense" },
  { id:"ce4", name:"Sức khỏe",  emoji:"💊", color:"#31b556", type:"expense" },
  { id:"ce5", name:"Giải trí",  emoji:"🎬", color:"#ab9121", type:"expense" },
  { id:"ce6", name:"Hóa đơn",   emoji:"💡", color:"#2a75d8", type:"expense" },
  { id:"ce7", name:"Giáo dục",  emoji:"📚", color:"#1d8c70", type:"expense" },
  { id:"ce8", name:"Nhà cửa",   emoji:"🏠", color:"#59615d", type:"expense" },
  { id:"ce9", name:"Làm đẹp",   emoji:"💅", color:"#d92e2e", type:"expense" },
  { id:"ce10",name:"Khác",      emoji:"📦", color:"#959d99", type:"expense" },
];
export const INCOME_CATEGORIES: Category[] = [
  { id:"ci1", name:"Lương",   emoji:"💰", color:"#279948", type:"income" },
  { id:"ci2", name:"Thưởng",  emoji:"🎁", color:"#ddbf42", type:"income" },
  { id:"ci3", name:"Đầu tư",  emoji:"📈", color:"#67a1eb", type:"income" },
  { id:"ci4", name:"Phụ cấp", emoji:"💳", color:"#2cb896", type:"income" },
  { id:"ci5", name:"Khác",    emoji:"💸", color:"#959d99", type:"income" },
];
export const ALL_CATEGORIES = [...EXPENSE_CATEGORIES, ...INCOME_CATEGORIES];

const tx = (id:string,type:TxType,amount:number,date:string,note:string,accountId:string,categoryId:string,toAccountId?:string): Transaction =>
  ({id,type,amount,date,note,accountId,categoryId,toAccountId});

export const INITIAL_TRANSACTIONS: Transaction[] = [
  tx("t1","expense",65000,"2026-04-13","Phở bò sáng","a1","ce1"),
  tx("t2","expense",45000,"2026-04-13","Grab đi làm","a1","ce2"),
  tx("t3","expense",32000,"2026-04-13","Cà phê buổi chiều","a1","ce1"),
  tx("t4","expense",320000,"2026-04-12","Tạp hóa cuối tuần","a1","ce1"),
  tx("t5","expense",85000,"2026-04-12","Xăng xe máy","a1","ce2"),
  tx("t6","income",12_000_000,"2026-04-10","Lương tháng 4","a2","ci1"),
  tx("t7","expense",1_500_000,"2026-04-10","Tiền nhà tháng 4","a2","ce8"),
  tx("t8","expense",399000,"2026-04-09","Netflix + Spotify","a4","ce5"),
  tx("t9","expense",250000,"2026-04-08","Cắt tóc","a1","ce9"),
  tx("t10","expense",1_200_000,"2026-04-07","Hóa đơn điện","a2","ce6"),
  tx("t11","expense",450000,"2026-04-07","Hóa đơn internet","a2","ce6"),
  tx("t12","expense",189000,"2026-04-06","Khóa học online","a4","ce7"),
  tx("t13","transfer",2_000_000,"2026-04-05","Tiết kiệm hàng tháng","a2","ci1","a3"),
  tx("t14","expense",450000,"2026-04-04","Rạp chiếu phim","a4","ce5"),
  tx("t15","expense",280000,"2026-04-03","Ăn trưa cùng đồng nghiệp","a1","ce1"),
  tx("t16","expense",1_890_000,"2026-04-02","Mua áo + quần","a4","ce3"),
  tx("t17","income",500_000,"2026-04-02","Phụ cấp xăng xe","a2","ci4"),
  tx("t18","expense",135000,"2026-04-01","Cà phê đầu tháng","a1","ce1"),
  tx("t19","income",12_000_000,"2026-03-10","Lương tháng 3","a2","ci1"),
  tx("t20","income",2_000_000,"2026-03-10","Thưởng quý 1","a2","ci2"),
  tx("t21","expense",1_500_000,"2026-03-10","Tiền nhà tháng 3","a2","ce8"),
  tx("t22","expense",1_150_000,"2026-03-09","Hóa đơn điện + nước","a2","ce6"),
  tx("t23","expense",450000,"2026-03-08","Internet + điện thoại","a2","ce6"),
  tx("t24","expense",280000,"2026-03-07","Siêu thị","a1","ce1"),
  tx("t25","expense",350000,"2026-03-06","Đặt đồ ăn online","a4","ce1"),
  tx("t26","expense",550000,"2026-03-05","Gym tháng 3","a4","ce4"),
  tx("t27","expense",2_400_000,"2026-03-04","Giày thể thao mới","a4","ce3"),
  tx("t28","transfer",2_000_000,"2026-03-04","Tiết kiệm tháng 3","a2","ci1","a3"),
  tx("t29","expense",75000,"2026-03-03","Grab đi làm","a1","ce2"),
  tx("t30","expense",320000,"2026-03-02","Ăn uống buổi tối","a1","ce1"),
  tx("t31","expense",189000,"2026-03-01","Thuốc vitamin","a1","ce4"),
  tx("t32","expense",155000,"2026-03-14","Cà phê đồng nghiệp","a1","ce1"),
  tx("t33","expense",90000,"2026-03-15","Taxi","a1","ce2"),
  tx("t34","expense",780000,"2026-03-16","Mua sách","a4","ce7"),
  tx("t35","expense",1_200_000,"2026-03-18","Mua quà sinh nhật","a4","ce3"),
  tx("t36","expense",450000,"2026-03-19","Xem concert","a4","ce5"),
  tx("t37","income",300_000,"2026-03-20","Chia tiền cùng nhóm","a1","ci5"),
  tx("t38","expense",260000,"2026-03-22","Ăn sáng","a1","ce1"),
  tx("t39","expense",340000,"2026-03-24","Grab đi khám bệnh","a1","ce2"),
  tx("t40","expense",650000,"2026-03-24","Khám bệnh + thuốc","a4","ce4"),
  tx("t41","expense",180000,"2026-03-26","Đặt pizza","a4","ce1"),
  tx("t42","expense",95000,"2026-03-27","Xăng xe","a1","ce2"),
  tx("t43","expense",1_350_000,"2026-03-28","Đồ dùng nhà","a4","ce8"),
  tx("t44","expense",299000,"2026-03-29","Netflix + Spotify","a4","ce5"),
  tx("t45","expense",85000,"2026-03-30","Cà phê buổi chiều","a1","ce1"),
];

export const INITIAL_BUDGETS: BudgetItem[] = [
  { categoryId:"ce1", limit:3_000_000 },
  { categoryId:"ce2", limit:1_000_000 },
  { categoryId:"ce3", limit:2_000_000 },
  { categoryId:"ce4", limit:500_000 },
  { categoryId:"ce5", limit:1_000_000 },
  { categoryId:"ce6", limit:2_500_000 },
  { categoryId:"ce7", limit:1_000_000 },
  { categoryId:"ce8", limit:5_000_000 },
  { categoryId:"ce9", limit:500_000 },
  { categoryId:"ce10",limit:500_000 },
];

export function fmtVND(n:number) {
  return new Intl.NumberFormat("vi-VN").format(Math.abs(Math.round(n)));
}
export function fmtVNDShort(n:number) {
  const abs = Math.abs(n);
  if (abs >= 1_000_000_000) return (abs/1_000_000_000).toFixed(1).replace(/\.0$/,"") + " tỷ";
  if (abs >= 1_000_000)     return (abs/1_000_000).toFixed(1).replace(/\.0$/,"") + " tr";
  if (abs >= 1_000)         return (abs/1_000).toFixed(0) + " k";
  return abs.toString();
}