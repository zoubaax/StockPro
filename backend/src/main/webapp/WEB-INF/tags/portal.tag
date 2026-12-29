<%@ tag pageEncoding="UTF-8" %>
<%@ attribute name="title" required="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<!doctype html>
<html lang="<c:out value="${sessionScope.portalLanguage}"/>">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title><c:out value="${title}"/> · StockPro</title>
  <link rel="stylesheet" href="<c:url value="${portalStyles}"/>">
</head>
<body>
  <div class="border-b border-slate-200 bg-white">
    <div class="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-4 px-5 py-4">
      <strong class="text-xl">StockPro</strong>
      <nav class="flex gap-4 text-sm">
        <a href="<c:url value="/"/>"><fmt:message key="dashboard" bundle="${portalLabels}"/></a>
        <a href="?lang=en" lang="en">English</a>
        <a href="?lang=fr" lang="fr">Français</a>
      </nav>
    </div>
  </div>
  <main class="mx-auto max-w-5xl px-5 py-8">
    <h1 class="mb-6 text-3xl font-semibold"><c:out value="${title}"/></h1>
    <jsp:doBody/>
  </main>
</body>
</html>
