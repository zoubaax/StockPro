<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ taglib prefix="ui" tagdir="/WEB-INF/tags" %>
<fmt:setLocale value="${sessionScope.portalLanguage}"/>
<fmt:setBundle basename="portal" var="portalLabels" scope="request"/>
<fmt:message key="receiving" bundle="${portalLabels}" var="title"/>
<c:url value="/internal/receiving" var="receivingUrl"/>
<ui:portal title="${title}">
  <c:if test="${not empty error or invalidCounts}">
    <p role="alert" class="mb-4 rounded-lg bg-red-50 p-4 text-red-900">
      <c:choose><c:when test="${invalidCounts}"><fmt:message key="invalidCounts" bundle="${portalLabels}"/></c:when>
      <c:otherwise><c:out value="${error}"/></c:otherwise></c:choose>
    </p>
  </c:if>
  <c:choose>
    <c:when test="${not empty receipt}">
      <a class="mb-5 inline-block text-sm font-semibold underline" href="${receivingUrl}"><fmt:message key="back" bundle="${portalLabels}"/></a>
      <section class="space-y-4 rounded-xl border border-slate-200 bg-white p-5">
        <h2 class="text-xl font-semibold"><c:out value="${receipt.reference()}"/></h2>
        <p><c:out value="${receipt.warehouse()}"/> · <c:out value="${receipt.client()}"/></p>
        <c:choose>
          <c:when test="${plan ne null}">
            <h3 class="font-semibold"><fmt:message key="plan" bundle="${portalLabels}"/></h3>
            <ul class="space-y-1">
              <c:forEach var="check" items="${checks}" varStatus="loop">
                <li><c:out value="${receipt.lines().get(loop.index).lot()}"/> ·
                  <fmt:message key="received" bundle="${portalLabels}"/> <c:out value="${check.received()}"/> ·
                  <fmt:message key="rejected" bundle="${portalLabels}"/> <c:out value="${check.rejected()}"/></li>
              </c:forEach>
            </ul>
            <c:if test="${empty plan}"><p><fmt:message key="noPlacement" bundle="${portalLabels}"/></p></c:if>
            <ul class="space-y-2">
              <c:forEach var="placement" items="${plan}">
                <li><c:out value="${placement.quantity()}"/> → <c:out value="${placement.path()}"/></li>
              </c:forEach>
            </ul>
            <form method="post" action="${receivingUrl}" class="flex flex-wrap items-center gap-4">
              <input type="hidden" name="csrf" value="<c:out value="${sessionScope.portalCsrf}"/>">
              <input type="hidden" name="id" value="${receipt.id()}">
              <input type="hidden" name="draft" value="<c:out value="${draftToken}"/>">
              <button name="action" value="confirm" class="rounded-lg bg-slate-900 px-4 py-2 font-semibold text-white"><fmt:message key="confirm" bundle="${portalLabels}"/></button>
              <a href="${receivingUrl}?id=${receipt.id()}" class="underline"><fmt:message key="reviewAgain" bundle="${portalLabels}"/></a>
            </form>
          </c:when>
          <c:otherwise>
            <form method="post" action="${receivingUrl}" class="space-y-4">
              <input type="hidden" name="csrf" value="<c:out value="${sessionScope.portalCsrf}"/>">
              <input type="hidden" name="id" value="${receipt.id()}">
              <c:forEach var="line" items="${receipt.lines()}">
                <fieldset class="grid gap-4 rounded-lg border border-slate-200 p-4 sm:grid-cols-2">
                  <legend class="px-2 font-semibold"><c:out value="${line.article()}"/> · <c:out value="${line.lot()}"/></legend>
                  <p class="sm:col-span-2"><fmt:message key="expected" bundle="${portalLabels}"/> <c:out value="${line.expected()}"/></p>
                  <label><fmt:message key="received" bundle="${portalLabels}"/><input type="number" required min="0" max="2147483647" name="received-${line.id()}"></label>
                  <label><fmt:message key="rejected" bundle="${portalLabels}"/><input type="number" required min="0" max="2147483647" name="rejected-${line.id()}" value="0"></label>
                  <label class="sm:col-span-2"><fmt:message key="reason" bundle="${portalLabels}"/><input name="reason-${line.id()}" maxlength="500"></label>
                </fieldset>
              </c:forEach>
              <button name="action" value="preview" class="rounded-lg bg-slate-900 px-4 py-2 font-semibold text-white"><fmt:message key="preview" bundle="${portalLabels}"/></button>
            </form>
          </c:otherwise>
        </c:choose>
      </section>
    </c:when>
    <c:otherwise>
      <nav class="mb-4 flex gap-4 text-sm font-semibold">
        <a href="${receivingUrl}" class="underline"><fmt:message key="pending" bundle="${portalLabels}"/></a>
        <a href="${receivingUrl}?completed=true" class="underline"><fmt:message key="completed" bundle="${portalLabels}"/></a>
      </nav>
      <section class="space-y-3 rounded-xl border border-slate-200 bg-white p-5">
        <c:if test="${empty rows.items()}"><p><fmt:message key="noReceipts" bundle="${portalLabels}"/></p></c:if>
        <c:forEach var="row" items="${rows.items()}">
          <article class="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-slate-200 p-4">
            <div><strong><c:out value="${row.reference()}"/></strong>
              <p class="text-sm text-slate-600"><c:out value="${row.warehouse()}"/> · <c:out value="${row.client()}"/> · <c:out value="${row.due()}"/></p></div>
            <c:if test="${canInspect and not completed}">
              <a class="rounded-lg border border-slate-300 px-3 py-2 text-sm font-semibold" href="${receivingUrl}?id=${row.id()}"><fmt:message key="inspect" bundle="${portalLabels}"/></a>
            </c:if>
          </article>
        </c:forEach>
        <div class="flex gap-4 text-sm">
          <c:if test="${page gt 0}"><a class="underline" href="${receivingUrl}?completed=${completed}&amp;page=${page-1}"><fmt:message key="previous" bundle="${portalLabels}"/></a></c:if>
          <c:if test="${rows.more()}"><a class="underline" href="${receivingUrl}?completed=${completed}&amp;page=${page+1}"><fmt:message key="next" bundle="${portalLabels}"/></a></c:if>
        </div>
      </section>
    </c:otherwise>
  </c:choose>
</ui:portal>
