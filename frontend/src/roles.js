export const roles = {
  ADMIN: {
    name: 'Administrator', title: 'Administration',
    description: 'Monitor accounts, client organizations and warehouses across StockPro.',
    scope: 'All warehouses', areas: ['User administration', 'Warehouse management', 'Audit history'],
  },
  CHEF_ENTREPOT: {
    name: 'Warehouse manager', title: 'Warehouse operations',
    description: 'Review the storage network across your assigned warehouses.',
    scope: 'Assigned warehouses', areas: ['Storage locations', 'Picking waves', 'Inventory control'],
  },
  PREPARATEUR: {
    name: 'Warehouse operator', title: 'Order preparation',
    description: 'Your assignments cover receiving, putaway and picking at your warehouse.',
    scope: 'Assigned warehouses', areas: ['Incoming goods', 'Putaway', 'Order picking'],
  },
  ACHETEUR: {
    name: 'Buyer', title: 'Procurement',
    description: 'Manage supplier relationships, purchase orders and replenishment.',
    scope: 'Purchasing', areas: ['Supplier catalog', 'Purchase orders', 'Replenishment'],
  },
  TRANSITAIRE: {
    name: 'Customs agent', title: 'Customs clearance',
    description: 'Prepare import and export records and track customs clearance.',
    scope: 'Customs', areas: ['Import records', 'Export records', 'Clearance status'],
  },
  COMPTABLE: {
    name: 'Accountant', title: 'Billing & payments',
    description: 'Track service invoices, customs charges and client payments.',
    scope: 'Accounting', areas: ['Service invoices', 'Customs charges', 'Payments'],
  },
  CLIENT: {
    name: 'Client', title: 'My inventory',
    description: 'Review your products, physical stock and reservations.',
    scope: 'Own organization', areas: ['Stock balances', 'Outbound orders', 'Shipment tracking'],
  },
}

export const metrics = {
  users: 'Linked accounts', clients: 'Clients', warehouses: 'Warehouses',
  assigned: 'Assigned warehouses', zones: 'Zones', locations: 'Storage locations',
  articles: 'Active articles', units: 'Units on hand', reserved: 'Reserved units', orders: 'Outbound orders',
}
