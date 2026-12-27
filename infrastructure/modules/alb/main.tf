locals {
  common_tags = merge(var.tags, { Module = "alb" })
  services = {
    identity   = { port = 8081, health = "/actuator/health" }
    document   = { port = 8082, health = "/actuator/health" }
    processing = { port = 8083, health = "/actuator/health" }
    enrichment = { port = 8084, health = "/actuator/health" }
  }
}

resource "aws_security_group" "alb" {
  name_prefix = "${var.name_prefix}-alb-"
  description = "Public application load balancer"
  vpc_id      = var.vpc_id

  ingress {
    description = "HTTPS"
    from_port   = 443
    to_port     = 443
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
  }

  ingress {
    description = "HTTP redirect"
    from_port   = 80
    to_port     = 80
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
  }

  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }

  tags = merge(local.common_tags, { Name = "${var.name_prefix}-alb-sg" })
}

resource "aws_lb" "this" {
  name                       = "${var.name_prefix}-alb"
  internal                   = false
  load_balancer_type         = "application"
  security_groups            = [aws_security_group.alb.id]
  subnets                    = var.public_subnet_ids
  drop_invalid_header_fields = true
  tags                       = merge(local.common_tags, { Name = "${var.name_prefix}-alb" })
}

resource "aws_lb_target_group" "this" {
  for_each             = local.services
  name                 = "${var.name_prefix}-${substr(each.key, 0, 5)}-tg"
  port                 = each.value.port
  protocol             = "HTTP"
  vpc_id               = var.vpc_id
  target_type          = "ip"
  deregistration_delay = 30

  health_check {
    enabled             = true
    path                = each.value.health
    matcher             = "200"
    interval            = 30
    timeout             = 5
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }

  tags = merge(local.common_tags, { Service = each.key })
}

resource "aws_lb_listener" "http" {
  load_balancer_arn = aws_lb.this.arn
  port              = 80
  protocol          = "HTTP"

  default_action {
    type = var.acm_certificate_arn != null ? "redirect" : "fixed-response"

    dynamic "redirect" {
      for_each = var.acm_certificate_arn != null ? [1] : []
      content {
        port        = "443"
        protocol    = "HTTPS"
        status_code = "HTTP_301"
      }
    }

    dynamic "fixed_response" {
      for_each = var.acm_certificate_arn == null ? [1] : []
      content {
        content_type = "text/plain"
        message_body = "HTTPS not configured"
        status_code  = "200"
      }
    }
  }
}

resource "aws_lb_listener" "https" {
  count             = var.acm_certificate_arn != null ? 1 : 0
  load_balancer_arn = aws_lb.this.arn
  port              = 443
  protocol          = "HTTPS"
  ssl_policy        = "ELBSecurityPolicy-TLS13-1-2-2021-06"
  certificate_arn   = var.acm_certificate_arn

  default_action {
    type = "fixed-response"
    fixed_response {
      content_type = "text/plain"
      message_body = "Not found"
      status_code  = "404"
    }
  }
}

resource "aws_lb_listener_rule" "identity" {
  count        = var.acm_certificate_arn != null ? 1 : 0
  listener_arn = aws_lb_listener.https[0].arn
  priority     = 10
  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.this["identity"].arn
  }
  condition {
    path_pattern {
      values = ["/api/v1/auth/*", "/api/v1/users/*", "/.well-known/jwks.json"]
    }
  }
}

resource "aws_lb_listener_rule" "identity_http" {
  count        = var.acm_certificate_arn == null ? 1 : 0
  listener_arn = aws_lb_listener.http.arn
  priority     = 10
  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.this["identity"].arn
  }
  condition {
    path_pattern {
      values = ["/api/v1/auth/*", "/api/v1/users/*", "/.well-known/jwks.json"]
    }
  }
}

resource "aws_lb_listener_rule" "document_http" {
  count        = var.acm_certificate_arn == null ? 1 : 0
  listener_arn = aws_lb_listener.http.arn
  priority     = 40
  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.this["document"].arn
  }
  condition {
    path_pattern {
      values = ["/api/v1/companies/*/documents", "/api/v1/companies/*/documents/*"]
    }
  }
}

resource "aws_lb_listener_rule" "processing_http" {
  count        = var.acm_certificate_arn == null ? 1 : 0
  listener_arn = aws_lb_listener.http.arn
  priority     = 20
  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.this["processing"].arn
  }
  condition {
    path_pattern {
      values = [
        "/api/v1/companies/*/documents/*/processing-result*",
        "/api/v1/companies/*/documents/*/processing-status*",
        "/api/v1/companies/*/analytics",
        "/api/v1/companies/*/analytics/*"
      ]
    }
  }
}

resource "aws_lb_listener_rule" "enrichment_http" {
  count        = var.acm_certificate_arn == null ? 1 : 0
  listener_arn = aws_lb_listener.http.arn
  priority     = 30
  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.this["enrichment"].arn
  }
  condition {
    path_pattern {
      values = ["/api/v1/companies/*/documents/*/enrichment*"]
    }
  }
}

resource "aws_lb_listener_rule" "document" {
  count        = var.acm_certificate_arn != null ? 1 : 0
  listener_arn = aws_lb_listener.https[0].arn
  priority     = 40
  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.this["document"].arn
  }
  condition {
    path_pattern {
      values = ["/api/v1/companies/*/documents", "/api/v1/companies/*/documents/*"]
    }
  }
}

resource "aws_lb_listener_rule" "processing" {
  count        = var.acm_certificate_arn != null ? 1 : 0
  listener_arn = aws_lb_listener.https[0].arn
  priority     = 20
  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.this["processing"].arn
  }
  condition {
    path_pattern {
      values = [
        "/api/v1/companies/*/documents/*/processing-result*",
        "/api/v1/companies/*/documents/*/processing-status*",
        "/api/v1/companies/*/analytics",
        "/api/v1/companies/*/analytics/*"
      ]
    }
  }
}

resource "aws_lb_listener_rule" "enrichment" {
  count        = var.acm_certificate_arn != null ? 1 : 0
  listener_arn = aws_lb_listener.https[0].arn
  priority     = 30
  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.this["enrichment"].arn
  }
  condition {
    path_pattern {
      values = ["/api/v1/companies/*/documents/*/enrichment*"]
    }
  }
}
